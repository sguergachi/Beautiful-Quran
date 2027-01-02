#!/usr/bin/env bash
# GPU-accelerated Android emulator pool for parallel agents.
#
#   serial=$(scripts/emu.sh lease "my-task")   # claim (and boot) a free emulator
#   ANDROID_SERIAL=$serial scripts/emu.sh run  # build, install, launch
#   EMU_COLD_BOOT=1 scripts/emu.sh lease      # skip a broken snapshot restore
#   ANDROID_SERIAL=$serial scripts/emu.sh shot /tmp/a.png
#   scripts/emu.sh release "$serial"           # give it back; stays warm briefly, then closes on idle
#
# Other commands: status, perf [reset], doctor, down (stops free slots to free RAM).
# A released slot stops after EMU_IDLE_MIN minutes (default 15; 0 keeps it warm).
# A boot short on host RAM stops unleased warm slots first; leased slots are left alone.
# Promo studio: EMU_CORES=6 scripts/emu.sh capture 5650 (same AVD, native QHD).
#
# Design (why it is fast and safe to share):
#   * One golden AVD holds a booted snapshot. Every pool slot is a -read-only
#     instance of it, so N agents boot in ~20s (vs ~40s cold) and need no AVD of
#     their own. Slots are rented homes: they stay warm between tenants and a
#     new tenant gets the app's data wiped (the QF content cache is kept), not a
#     reboot. An idle released slot closes after EMU_IDLE_MIN minutes.
#   * Host GPU via -gpu host (NVIDIA GLES translator); Vulkan is left off, it
#     is the path that has crashed the renderer. -no-window still needs a live
#     X display for the GL context, so DISPLAY/XAUTHORITY are discovered.
#   * -no-audio: agents never play recitation through the user's speakers.
#   * Leases live in tmpfs under flock, so two agents can't take one slot; a
#     lease untouched for EMU_LEASE_TTL seconds is considered abandoned.
#   * `run` AOT-compiles the app after install; without it a fresh install is
#     interpreted and janks badly regardless of GPU.
#   * Booting refuses when host RAM is short. Swapping emulators are what made
#     earlier runs crawl at 2-3 fps.
#   * Every boot sweeps crashed emulators' temp overlays (multi-GB qcow2s a
#     segfault never reclaims); a full /tmp wedges adb and boots.
#   * A slot is judged by its qemu process, not only by `adb devices`: a restarted
#     adb server lists a running emulator only after it re-registers. Booting onto
#     a port a live emulator holds made a ghost (12 Dec 2026): the new qemu found
#     the port taken, booted anyway with no console or adb, and held 3 GB for two
#     days, unreachable by `emu kill`. Now a held port is adopted (or the lease
#     fails), a failed boot stops its own qemu, and `status`, `doctor` and `down`
#     find ghosts by process.
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SELF="$SCRIPT_DIR/$(basename -- "${BASH_SOURCE[0]}")"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
# shellcheck source=android_env.sh
source "$SCRIPT_DIR/android_env.sh"

GOLD="${EMU_GOLD:-BeautifulQuran_gold_35}"
SNAPSHOT=pool_ready
SLOTS="${EMU_SLOTS:-4}"
BASE_PORT=5600            # slot i -> console port BASE_PORT+2i, serial emulator-<port>
GOLD_PORT=5598
RAM="${EMU_RAM:-3072}"    # MB; a 260MB APK install crashed surfaceflinger at 2GB
CORES="${EMU_CORES:-3}"
LEASE_TTL="${EMU_LEASE_TTL:-7200}"
BOOT_TIMEOUT="${EMU_BOOT_TIMEOUT:-240}"
ADB_WAIT="${EMU_ADB_WAIT:-60}"  # s for a restarted adb server to list a running emulator again
IDLE_MIN="${EMU_IDLE_MIN:-15}"
[[ "$IDLE_MIN" =~ ^[0-9]+([.][0-9]+)?$ ]] || IDLE_MIN=15
IDLE_SECONDS="$(awk -v m="$IDLE_MIN" 'BEGIN { printf "%.0f", m * 60 }')"
STATE="${XDG_RUNTIME_DIR:-/tmp}/bq-emu"
ADB="$ANDROID_HOME/platform-tools/adb"
EMULATOR="$ANDROID_HOME/emulator/emulator"
mkdir -p "$STATE"
# Start the adb daemon before any lock is taken: one spawned under a flock
# inherits its fd and holds the lock for as long as it lives, hanging every
# later lease and `down`.
"$ADB" start-server >/dev/null 2>&1 || true

log() { printf '==> %s\n' "$*" >&2; }
fail() { printf 'error: %s\n' "$*" >&2; exit 1; }
serial_of() { echo "emulator-$((BASE_PORT + 2 * $1))"; }
port_of() { echo "${1#emulator-}"; }
is_pool_serial() {
  local i
  for ((i = 0; i < SLOTS; i++)); do [[ "$(serial_of "$i")" == "$1" ]] && return 0; done
  return 1
}
# </dev/null: adb shell would otherwise eat the stdin of any `while read` loop around it
adb_s() { "$ADB" -s "$1" "${@:2}" < /dev/null; }
# On any exit, undo half-finished claims: a lease on a slot that never booted,
# or a golden emulator still holding its AVD.
CLAIMED="" BUILDING_GOLD="" BOOTING_PORT="" ADOPTED=""
cleanup() {
  [[ -z "$CLAIMED" ]] || rm -f "$STATE/$CLAIMED.lease"
  [[ -z "$BUILDING_GOLD" ]] || "$ADB" -s "emulator-$GOLD_PORT" emu kill >/dev/null 2>&1 || true
  # A boot that failed or timed out frees its slot; its qemu must go with it, or
  # the next lease boots a second one onto the same port.
  # shellcheck disable=SC2046  # one word per pid
  [[ -z "$BOOTING_PORT" ]] || stop_pids $(qemu_on_port "$BOOTING_PORT")
}
trap cleanup EXIT
trap 'exit 130' INT TERM HUP   # an interrupted lease cleans up too
mem_avail_mb() { awk '/MemAvailable/ { print int($2 / 1024) }' /proc/meminfo; }
is_up() { "$ADB" devices | grep -q "^$1[[:space:]]*device"; }

# Emulator processes, by process rather than through adb.
qemu_on_port() { pgrep -f "^[^ ]*qemu-system[^ ]* .*-port $1( |\$)" || true; }
pool_qemus() { pgrep -f "^[^ ]*qemu-system[^ ]* .*-avd $GOLD( |\$)" || true; }
port_of_pid() { tr '\0' ' ' < "/proc/$1/cmdline" 2>/dev/null | grep -oP -- '-port \K[0-9]+' | head -n1 || true; }
age_of_pid() { ps -o etimes= -p "$1" 2>/dev/null | tr -d ' ' || true; }
# The pid listening on an emulator's console port (127.0.0.1:<port>), if any.
console_owner() { ss -Hltnp "sport = :$1" 2>/dev/null | grep -oP 'pid=\K[0-9]+' | head -n1 || true; }
# A ghost: a qemu of the pool's AVD that does not hold its own console port, so
# neither adb nor `emu kill` can reach it. Young ones may still be binding.
is_ghost() {
  local pid="$1" port age
  port="$(port_of_pid "$pid")"; age="$(age_of_pid "$pid")"
  [[ -n "$port" && -n "$age" ]] || return 1
  (( age > BOOT_TIMEOUT )) && [[ "$(console_owner "$port")" != "$pid" ]]
}
ghost_pids() { local pid; for pid in $(pool_qemus); do is_ghost "$pid" && echo "$pid"; done; return 0; }
any_alive() { local pid; for pid in "$@"; do kill -0 "$pid" 2>/dev/null && return 0; done; return 1; }
# TERM, then KILL after the emulator's own 20 s shutdown grace.
stop_pids() {
  local t
  (($#)) || return 0
  kill "$@" 2>/dev/null || true
  for ((t = 0; t < 30; t++)); do any_alive "$@" || return 0; sleep 1; done
  kill -9 "$@" 2>/dev/null || true
}

# A headless host-GPU emulator still needs an X display for its GL context.
gl_env() {
  local sock x
  if [[ ! -r "${XAUTHORITY:-}" ]]; then
    for x in "/run/user/$(id -u)"/xauth_* "$HOME/.Xauthority"; do
      [[ -r "$x" ]] && { export XAUTHORITY="$x"; break; }
    done
  fi
  if [[ -z "${DISPLAY:-}" ]]; then
    for sock in /tmp/.X11-unix/X*; do
      [[ -S "$sock" ]] && { export DISPLAY=":${sock##*/X}"; break; }
    done
  fi
  [[ -n "${DISPLAY:-}" ]] || { echo "error: no X display for host GPU (start from the desktop or set DISPLAY)" >&2; return 1; }
}

wait_boot() {
  local serial="$1" port deadline=$((SECONDS + BOOT_TIMEOUT))
  port="$(port_of "$serial")"
  until [[ "$(adb_s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; do
    # the launcher takes a moment to exec qemu, so only judge it dead after a grace period
    (( SECONDS > deadline - BOOT_TIMEOUT + 10 )) && ! pgrep -f "qemu-system.* -port $port( |\$)" >/dev/null && fail "$serial died while booting; see $STATE/$serial.log"
    (( SECONDS < deadline )) || fail "$serial not booted after ${BOOT_TIMEOUT}s; see $STATE/$serial.log"
    sleep 0.5
  done
  # install fails with 'Broken pipe' until the package service is up, and
  # boot_completed can precede it
  until adb_s "$serial" shell pm path android >/dev/null 2>&1; do
    (( SECONDS < deadline )) || fail "$serial has no package service after ${BOOT_TIMEOUT}s; see $STATE/$serial.log"
    sleep 0.5
  done
  adb_s "$serial" shell input keyevent 82 >/dev/null 2>&1 || true
}

launch() {  # serial, extra emulator args...
  local serial="$1"; shift
  gl_env
  setsid -f "$EMULATOR" -avd "$GOLD" -port "$(port_of "$serial")" \
    -no-window -no-audio -no-boot-anim -no-metrics \
    -gpu host -accel on -feature -Vulkan -netdelay none -netspeed full \
    "$@" > "$STATE/$serial.log" 2>&1 < /dev/null 7>&- 8>&-   # the emulator must not inherit (and so pin) our locks
}

# One-time: create the golden AVD, cold boot it, park the snapshot every slot loads.
build_gold() {
  [[ -d "$HOME/.android/avd/$GOLD.avd/snapshots/$SNAPSHOT" ]] && return 0
  log "Building golden AVD $GOLD (one-time, ~2 min)"
  local cfg="$HOME/.android/avd/$GOLD.avd/config.ini" kv serial="emulator-$GOLD_PORT"
  if [[ ! -f "$cfg" ]]; then
    printf 'no\n' | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd --force \
      --name "$GOLD" --package "system-images;android-35;google_apis;x86_64" --device pixel_7 >&2
  fi
  for kv in hw.gpu.enabled=yes hw.gpu.mode=host "hw.ramSize=$RAM" "hw.cpu.ncore=$CORES"; do
    if grep -q "^${kv%%=*}=" "$cfg"; then sed -i "s|^${kv%%=*}=.*|$kv|" "$cfg"; else echo "$kv" >> "$cfg"; fi
  done
  [[ -z "$(qemu_on_port "$GOLD_PORT")" ]] || fail "an emulator already runs on the golden port $GOLD_PORT; stop it first"
  BUILDING_GOLD=1
  # -no-snapshot-save: otherwise killing it writes a multi-GB default_boot too
  launch "$serial" -no-snapshot-load -no-snapshot-save
  BOOTING_PORT="$GOLD_PORT"
  wait_boot "$serial"
  adb_s "$serial" shell 'settings put global verifier_verify_adb_installs 0
    settings put global package_verifier_enable 0
    settings put global hide_error_dialogs 1
    settings put system screen_off_timeout 2147483647
    svc power stayon true'
  adb_s "$serial" emu avd snapshot save "$SNAPSHOT" >&2
  adb_s "$serial" emu kill >/dev/null 2>&1 || true
  while pgrep -f "qemu-system.* -port $GOLD_PORT( |\$)" >/dev/null; do sleep 1; done
  BUILDING_GOLD="" BOOTING_PORT=""
}

# Crashed emulators leave multi-GB userdata overlays in $TMPDIR/android-$USER,
# one per dead boot, never reclaimed. Sweep scratch no live process holds and
# old enough that no booting emulator could still be creating it. Crash
# reports and netsim state stay. Always succeeds: a failed sweep must never
# fail the boot that triggered it.
sweep_stale_temps() {
  local dir="${TMPDIR:-/tmp}/android-$(id -un)" f age now freed=0 n=0 sz
  [[ -d "$dir" ]] || return 0
  command -v fuser >/dev/null || { log "fuser missing; skipping stale-temp sweep"; return 0; }
  now=$(date +%s)
  for f in "$dir"/emulator-* "$dir"/runCommand_*; do
    [[ -e "$f" ]] || continue
    age=$(( now - $(stat -c %Y "$f" 2>/dev/null || echo "$now") ))
    (( age > 300 )) || continue
    fuser -s "$f" 2>/dev/null && continue
    if [[ -d "$f" ]]; then
      rmdir "$f" 2>/dev/null && n=$(( n + 1 )) || true   # empty dirs only; fails closed on races
    else
      sz=$(du -sb "$f" 2>/dev/null | cut -f1); freed=$(( freed + ${sz:-0} ))
      rm -f "$f" && n=$(( n + 1 )) || true
    fi
  done
  (( n > 0 )) && log "Swept $n stale emulator temp(s), freeing $(( freed / 1024 / 1024 ))MB"
  return 0
}

boot_slot() {
  local serial="$1" port pid owner t
  port="$(port_of "$serial")"
  is_up "$serial" && return 0
  # Cold boots are serialized: concurrent ones would all pass the RAM check
  # before any of them has allocated, and together swap the host.
  exec 7> "$STATE/boot.lock"; flock 7
  is_up "$serial" && return 0
  # adb may not list a running emulator (its server restarted, and the emulator
  # has not re-registered yet). Never boot a second one onto its port.
  owner="$(console_owner "$port")"
  if [[ -n "$owner" ]]; then
    if ! tr '\0' ' ' < "/proc/$owner/cmdline" 2>/dev/null | grep -qE '^[^ ]*qemu-system'; then
      fail "port $port is held by pid $owner ($(ps -o comm= -p "$owner")), not an emulator; $serial can't boot"
    fi
    log "$serial is running (qemu pid $owner) but adb doesn't list it; waiting up to ${ADB_WAIT}s for adb"
    for ((t = 0; t < ADB_WAIT * 2; t++)); do
      if is_up "$serial"; then ADOPTED=1; exec 7>&-; return 0; fi
      sleep 0.5
    done
    fail "$serial is running (qemu pid $owner) but adb still doesn't list it. Don't boot another; \`emu.sh down\` stops it if its slot is free"
  fi
  # A qemu on this port that holds no console port is a ghost of an earlier boot
  # (boots are serialized and time out, so none is still starting).
  for pid in $(qemu_on_port "$port"); do
    t="$(age_of_pid "$pid")"; [[ -n "$t" ]] || continue   # exited meanwhile
    (( t > BOOT_TIMEOUT )) || fail "qemu pid $pid is starting on port $port outside the pool's boot lock; not booting $serial"
    log "Stopping ghost qemu pid $pid on port $port (held no console port)"
    stop_pids "$pid"
  done
  sweep_stale_temps
  local need=$((RAM + 1024))  # RSS runs ~0.7GB over the guest RAM (GPU buffers)
  if [[ -z "${EMU_FORCE:-}" ]] && (( $(mem_avail_mb) < need )); then
    # A warm free slot is only a convenience; a boot that needs the RAM wins.
    # Never touch a leased slot or an emulator outside the pool.
    stop_free_slots "$serial"
    for ((t = 0; t < 20 && $(mem_avail_mb) < need; t++)); do sleep 0.5; done
  fi
  if [[ -z "${EMU_FORCE:-}" ]] && (( $(mem_avail_mb) < need )); then
    status >&2
    fail "only $(mem_avail_mb)MB RAM available, need ~${need}MB per emulator. Release a leased one, or EMU_FORCE=1"
  fi
  build_gold
  if [[ "${EMU_CAPTURE_SIZE:-}" == "1440x3200" ]] && (( $(port_of "$serial") >= 5650 )); then
    # A snapshot restores its original framebuffer, even with a different
    # skin. Native QHD capture must cold boot; the shared test pool stays warm.
    log "Booting $serial with a native 1440x3200 framebuffer"
    launch "$serial" -read-only -no-snapshot-load -no-snapshot-save -cores "$CORES" \
      -skin 1440x3200 -grpc "$(( $(port_of "$serial") + 3000 ))" -grpc-use-token
  elif [[ "${EMU_COLD_BOOT:-0}" == 1 ]]; then
    log "Cold-booting $serial (snapshot restore disabled)"
    launch "$serial" -read-only -no-snapshot-load -no-snapshot-save -cores "$CORES"
  else
    log "Booting $serial from snapshot"
    launch "$serial" -read-only -snapshot "$SNAPSHOT" -no-snapshot-save -cores "$CORES"
  fi
  BOOTING_PORT="$port"
  wait_boot "$serial"
  BOOTING_PORT=""
  if [[ "${EMU_CAPTURE_SIZE:-}" == "1440x3200" ]] && (( $(port_of "$serial") >= 5650 )); then
    adb_s "$serial" shell wm density 560 >/dev/null
  fi
  exec 7>&-
}

# Gives the next tenant a clean app: no bookmarks, settings or reading place.
# The Quran Foundation content and timing caches are kept, because they are
# public reference data and the first sync is ~95MB / ~2 minutes: a tenant that
# judged page numbers or English glosses before it finished saw them missing.
# Keeping them needs run-as, i.e. a debuggable build; any other state (release
# build, app not installed) falls back to a full `pm clear`. EMU_KEEP_QF=0 forces
# the full clear.
wipe_app_state() {
  local serial="$1"
  adb_s "$serial" shell 'am force-stop com.beautifulquran' >/dev/null 2>&1 || true
  if [[ "${EMU_KEEP_QF:-1}" != 0 ]] && adb_s "$serial" shell \
      'run-as com.beautifulquran sh -c "
        for d in files databases shared_prefs cache code_cache; do rm -rf \$d/* 2>/dev/null; done
        find no_backup -maxdepth 1 -type f ! -name \"qf-*\" -delete 2>/dev/null
        test -f no_backup/qf-content-cache.db"' >/dev/null 2>&1; then
    log "Kept the QF content cache on $serial (EMU_KEEP_QF=0 to drop it)"
  else
    adb_s "$serial" shell 'pm clear com.beautifulquran' >/dev/null 2>&1 || true
  fi
  adb_s "$serial" shell 'input keyevent 3' >/dev/null 2>&1 || true
}

# Prints the serial of a free (or abandoned) slot, ready to use. Slots are
# rented homes: they stay booted between tenants, so a warm one is preferred and
# only its app state is wiped. A cold slot is booted only when none is warm.
lease() {
  local label="${1:-$(basename "$PWD")}" i serial f warm="" cold=""
  exec 8> "$STATE/lease.lock"; flock 8
  for ((i = 0; i < SLOTS; i++)); do
    serial="$(serial_of "$i")"; f="$STATE/$serial.lease"
    [[ -f "$f" ]] && (( $(date +%s) - $(stat -c %Y "$f") < LEASE_TTL )) && continue
    if is_up "$serial"; then warm="${warm:-$serial}"; else cold="${cold:-$serial}"; fi
  done
  local got="${warm:-$cold}"
  if [[ -n "$got" ]]; then
    echo "$label" > "$STATE/$got.lease"
    rm -f "$STATE/$got.idle"
    CLAIMED="$got"
  fi
  exec 8>&-
  [[ -n "$got" ]] || { status >&2; fail "all $SLOTS slots are leased; wait, or release one that is idle"; }
  if [[ "$got" == "$warm" ]]; then
    log "Reusing warm $got"
    wipe_app_state "$got"
  else
    boot_slot "$got"
    # a running slot adb had lost: a previous tenant's app state is still on it
    [[ -z "$ADOPTED" ]] || wipe_app_state "$got"
  fi
  CLAIMED=""
  echo "$got"
}

need_serial() {
  SERIAL="${ANDROID_SERIAL:-}"
  [[ -n "$SERIAL" ]] || fail "set ANDROID_SERIAL (use: ANDROID_SERIAL=\$(scripts/emu.sh lease) ...)"
  # keeps a live lease alive; never resurrects a released one or adopts an unleased slot
  [[ ! -f "$STATE/$SERIAL.lease" ]] || touch "$STATE/$SERIAL.lease"
}

status() {
  local s name f label rss
  printf '%-15s %-26s %-6s %s\n' SERIAL AVD RSS LEASE
  while read -r s; do
    name="$(adb_s "$s" emu avd name 2>/dev/null | head -n1 | tr -d '\r')"
    rss="$(ps -o rss= -p "$(pgrep -f "qemu-system.* -port ${s#emulator-}( |\$)" | head -n1)" 2>/dev/null | awk '{printf "%dMB", $1/1024}')"
    f="$STATE/$s.lease"
    if [[ -f "$f" ]]; then label="$(cat "$f") ($(( ($(date +%s) - $(stat -c %Y "$f")) / 60 ))m idle)"
    elif [[ -f "$STATE/$s.idle" ]]; then label="free ($(( ($(date +%s) - $(stat -c %Y "$STATE/$s.idle")) / 60 ))m idle)"
    else label=free; fi
    [[ "$name" == "$GOLD" ]] || label=external
    printf '%-15s %-26s %-6s %s\n' "$s" "${name:-?}" "${rss:-?}" "$label"
  done < <("$ADB" devices | awk '/^emulator-[0-9]+[[:space:]]+device$/ { print $1 }')
  unseen_rows
  printf 'host RAM available: %sMB, pool: %s slots x %sMB\n' "$(mem_avail_mb)" "$SLOTS" "$RAM"
}

# Pool emulators adb does not list: ghosts (no console port; only `down` stops
# them) and running slots a restarted adb server has not re-found yet.
unseen_rows() {
  local pid port rss what
  for pid in $(pool_qemus); do
    port="$(port_of_pid "$pid")"
    [[ -n "$port" ]] && ! is_up "emulator-$port" || continue
    rss="$(ps -o rss= -p "$pid" 2>/dev/null | awk '{printf "%dMB", $1/1024}')"
    if is_ghost "$pid"; then what="GHOST pid $pid, $(( $(age_of_pid "$pid") / 60 ))m old: \`emu.sh down\` stops it"
    else what="not listed by adb (pid $pid)"; fi
    printf '%-15s %-26s %-6s %s\n' "emulator-$port" "$GOLD" "${rss:-?}" "$what"
  done
}

cmd_release() {
  local serial="${1:-${ANDROID_SERIAL:-}}" stamp
  [[ -n "$serial" ]] || fail "usage: emu.sh release <serial>"
  rm -f "$STATE/$serial.lease"
  if is_pool_serial "$serial" && (( IDLE_SECONDS > 0 )); then
    stamp="$(date +%s%N)-$$"
    printf '%s\n' "$stamp" > "$STATE/$serial.idle"
    # Detached: must not inherit our locks or keep the caller's shell alive.
    setsid -f bash -c 'sleep "$1"; exec "$2" _idle-stop "$3" "$4"' _ \
      "$IDLE_SECONDS" "$SELF" "$serial" "$stamp" </dev/null >/dev/null 2>&1 7>&- 8>&-
    log "released $serial (stops after ${IDLE_MIN}m idle; \`emu.sh down\` frees it now)"
  else
    rm -f "$STATE/$serial.idle"
    log "released $serial (still booted for the next tenant; \`emu.sh down\` frees its RAM)"
  fi
}

# Stops a released pool slot when its idle timer fires, unless someone leased
# or released it again meanwhile. Run detached by cmd_release.
cmd_idle_stop() {
  local serial="$1" stamp="$2" f="$STATE/$1.lease" marker="$STATE/$1.idle"
  is_pool_serial "$serial" || return 0
  exec 7> "$STATE/boot.lock"; flock 7
  exec 8> "$STATE/lease.lock"; flock 8
  if [[ -f "$f" ]] && (( $(date +%s) - $(stat -c %Y "$f") < LEASE_TTL )); then
    return 0
  fi
  [[ "$(cat "$marker" 2>/dev/null || true)" == "$stamp" ]] || return 0
  rm -f "$f" "$marker"
  if is_up "$serial" || [[ -n "$(console_owner "$(port_of "$serial")")" ]]; then
    log "Stopping idle $serial (${IDLE_MIN}m after release)"
    stop_pool_slot "$serial"
  fi
}

cmd_run() {  # [--release] [--apk FILE]
  local variant=debug apk=""
  while (($#)); do
    case "$1" in
      --release) variant=release ;;
      --apk) apk="$2"; shift ;;
      *) fail "usage: emu.sh run [--release] [--apk FILE]" ;;
    esac
    shift
  done
  need_serial
  if [[ -z "$apk" ]]; then
    require_android_java_21
    [[ -f "$REPO_ROOT/data/quran.db" ]] || (cd "$REPO_ROOT" && python3 tools/build_db.py)
    (cd "$REPO_ROOT" && ./gradlew "assemble${variant^}" >&2)
    apk="$(ls -t "$REPO_ROOT"/app/build/outputs/apk/"$variant"/*.apk | head -n1)"
  fi
  log "Installing $(basename "$apk")"
  adb_s "$SERIAL" install -r -t "$apk" >&2
  # A fresh install runs un-AOT-compiled code: measured 18% janky / 21ms p50 vs
  # 0% / 5ms after this 4s step. Skip with EMU_COMPILE=0.
  [[ "${EMU_COMPILE:-1}" == 0 ]] || adb_s "$SERIAL" shell cmd package compile -f -m speed com.beautifulquran >/dev/null
  adb_s "$SERIAL" shell am start -S -n com.beautifulquran/.MainActivity >/dev/null
  log "running on $SERIAL"
}

cmd_perf() {
  need_serial
  if [[ "${1:-}" == reset ]]; then
    adb_s "$SERIAL" shell dumpsys gfxinfo com.beautifulquran reset >/dev/null; return
  fi
  adb_s "$SERIAL" shell dumpsys SurfaceFlinger | grep -m1 'GLES:' | cut -c1-140
  adb_s "$SERIAL" shell dumpsys gfxinfo com.beautifulquran \
    | grep -E 'Total frames|Janky frames:|percentile' >&2
  echo "(emulator frame times measure the host; compare revisions, never publish them)" >&2
}

cmd_doctor() {
  local ok=1 s
  [[ -r /dev/kvm && -w /dev/kvm ]] && echo "ok   KVM" || { echo "FAIL /dev/kvm not usable"; ok=0; }
  if gl_env 2>/dev/null; then echo "ok   X display $DISPLAY"; else echo "FAIL no X display (host GPU can't start)"; ok=0; fi
  if command -v nvidia-smi >/dev/null; then
    nvidia-smi -L >/dev/null 2>&1 && echo "ok   $(nvidia-smi -L | head -n1 | cut -d'(' -f1)" || { echo "FAIL nvidia driver mismatch (reboot)"; ok=0; }
  fi
  echo "     host RAM available: $(mem_avail_mb)MB; swap used: $(free -m | awk '/Swap/ {print $3}')MB"
  while read -r s; do
    echo "     $s: $(adb_s "$s" shell dumpsys SurfaceFlinger 2>/dev/null | grep -m1 'GLES:' | grep -o 'Translator ([^)]*)' | head -n1)"
  done < <("$ADB" devices | awk '/^emulator-[0-9]+[[:space:]]+device$/ { print $1 }')
  [[ -d "$HOME/.android/avd/$GOLD.avd/snapshots/$SNAPSHOT" ]] && echo "ok   golden snapshot" || echo "     golden snapshot builds on first lease (~2 min)"
  local ghosts; ghosts="$(ghost_pids | tr '\n' ' ')"
  if [[ -n "${ghosts// }" ]]; then echo "FAIL ghost emulator(s), pid ${ghosts% }: no console or adb port; \`emu.sh down\` stops them"; ok=0
  else echo "ok   no ghost emulators"; fi
  (( ok )) || exit 1
}

# Stops one pool slot, whether or not adb lists it.
stop_pool_slot() {
  local serial="$1" pid
  if is_up "$serial"; then
    adb_s "$serial" emu kill >/dev/null 2>&1 || true
  else
    pid="$(console_owner "$(port_of "$serial")")"
    [[ -n "$pid" ]] && tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null | grep -qE "^[^ ]*qemu-system[^ ]* .*-avd $GOLD( |\$)" \
      && { log "Stopping $serial (pid $pid, not listed by adb)"; stop_pids "$pid"; }
  fi
}

# Stops free slots only (a leased one has a tenant), and every ghost. $1, if
# set, is the slot being booted and is left alone. Caller holds boot.lock; this
# takes lease.lock itself so a lease can't claim a slot while it is stopped.
stop_free_slots() {
  local keep="${1:-}" i serial f ghosts
  exec 8> "$STATE/lease.lock"; flock 8   # not while a lease is picking a slot
  for ((i = 0; i < SLOTS; i++)); do
    serial="$(serial_of "$i")"; f="$STATE/$serial.lease"
    [[ "$serial" == "$keep" ]] && continue
    [[ -f "$f" ]] && (( $(date +%s) - $(stat -c %Y "$f") < LEASE_TTL )) && continue
    rm -f "$f" "$STATE/$serial.idle"
    if is_up "$serial"; then log "Stopping free $serial"; fi
    stop_pool_slot "$serial"
  done
  ghosts="$(ghost_pids)"
  if [[ -n "$ghosts" ]]; then
    log "Stopping ghost emulator(s): $(echo $ghosts)"
    # shellcheck disable=SC2086
    stop_pids $ghosts
  fi
  exec 8>&-
}

cmd_down() {
  exec 7> "$STATE/boot.lock"; flock 7    # not while one is booting
  stop_free_slots
}

cmd_capture() {
  local port="${1:-5650}"
  EMU_CAPTURE_SIZE="${EMU_CAPTURE_SIZE:-1440x3200}"
  [[ "$port" =~ ^[0-9]{4,5}$ ]] && (( port >= 5650 && port <= 5688 && port % 2 == 0 )) || fail "capture port must be even, 5650-5688"
  [[ "$CORES" =~ ^[1-8]$ ]] || fail "capture cores must be 1-8"
  boot_slot "emulator-$port"
  echo "emulator-$port"
}

case "${1:-}" in
  lease) shift; lease "$@" ;;
  capture) shift; cmd_capture "$@" ;;
  release) shift; cmd_release "$@" ;;
  _idle-stop) shift; cmd_idle_stop "$@" ;;
  status) status ;;
  run) shift; cmd_run "$@" ;;
  shot) shift; need_serial; adb_s "$SERIAL" exec-out screencap -p > "${1:-/tmp/emu-$SERIAL.png}"; echo "${1:-/tmp/emu-$SERIAL.png}" ;;
  perf) shift; cmd_perf "$@" ;;
  doctor) cmd_doctor ;;
  down) cmd_down ;;
  *) sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
esac
