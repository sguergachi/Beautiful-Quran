"""Emulators for takes: find them, start more, get the app onto them.

Capture emulators are read-only instances of the pool's golden AVD
(scripts/emu.sh), cold-booted with a native 1440×3200 framebuffer and six cores, on
ports from 5650 up (the pool uses 5600-5606). Several can run at once, so
several takes can record in parallel; each needs the app installed and its
Quran page data downloaded once ("prepare"), because a read-only instance
starts from the golden data every boot.

Audio stays -no-audio: capture taps the emulator's PCM stream, so nothing
plays through the host speakers. The ordinary test pool keeps its warm snapshot.
"""
import fcntl
import io
import functools
import json
import os
import queue
import re
import shutil
import socket
import subprocess
import threading
import time
from concurrent.futures import ThreadPoolExecutor

from spec import CACHE, REPO

APP = "com.beautifulquran"
CAPTURE_BASE = 5650
POOL_PORTS = range(5600, 5608, 2)
# The app is always built from the latest master, in a checkout of its own: the
# studio may run from any branch, and building that one shipped a month-old app.
REF = "origin/master"
APP_SRC = os.path.join(CACHE, "app-master")
DEFAULT_APK = os.path.join(APP_SRC, "app", "build", "outputs", "apk", "release", "app-release.apk")
APK_SIDECAR = DEFAULT_APK + ".json"   # what revision a studio-built APK came from
INSTALL_RECORDS = os.path.join(CACHE, "emu_installs.json")  # what build each emulator was last prepared with
BOOT_SECONDS = 25            # native capture cold boot, for the progress estimate
BUILD_SECONDS = 240          # release build, for the progress estimate


def adb(serial, *a, timeout=15, check=False):
    r = subprocess.run(["adb", "-s", serial, *a], capture_output=True, text=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(a)}: {r.stderr.strip() or r.stdout.strip()}")
    return r.stdout


def serials():
    out = subprocess.run(["adb", "devices"], capture_output=True, text=True, timeout=10).stdout
    return [l.split()[0] for l in out.splitlines()[1:] if l.startswith("emulator-") and l.split()[-1] == "device"]


def port_of(serial):
    return int(serial.split("-")[1])


def emulator_kind(port):
    """capture for Promo Studio's own ports, pool for the shared test slots,
    and external for anything else (such as a live device-preview emulator)."""
    if port >= CAPTURE_BASE:
        return "capture"
    return "pool" if port in POOL_PORTS else "external"


def info(serial):
    """What the editor shows for one emulator; never raises."""
    port = port_of(serial)
    d = {"serial": serial, "port": port, "kind": emulator_kind(port),
         "booted": False, "app": False, "cores": None, "size": None, "error": None,
         "app_version": None, "app_commit": None}
    try:
        d["booted"] = adb(serial, "shell", "getprop", "sys.boot_completed", timeout=5).strip() == "1"
        if d["booted"]:
            d["app"] = "package:" in adb(serial, "shell", "pm", "path", APP, timeout=8)
            d["cores"] = int(adb(serial, "shell", "nproc", timeout=5).strip() or 0) or None
            m = re.findall(r"(\d+)x(\d+)", adb(serial, "shell", "wm", "size", timeout=5))
            d["size"] = f"{m[-1][0]}x{m[-1][1]}" if m else None
            if d["app"]:
                try:
                    inst = installed_app(serial)
                    d["app_version"], d["app_commit"] = inst["version"], inst["commit"]
                except Exception:
                    pass                        # the row still lists; the build just reads unknown
    except Exception as e:                      # a wedged emulator still lists
        d["error"] = str(e)
    return d


def list_all():
    ss = serials()
    with ThreadPoolExecutor(max(1, len(ss))) as ex:
        return sorted(ex.map(info, ss), key=lambda d: d["port"])


def parse_dumpsys_version(text):
    """The installed app's version as `name (code)`, e.g. `0.12 (13)`, or None."""
    code = re.search(r"versionCode=(\d+)", text)
    name = re.search(r"versionName=([^\s]+)", text)
    if not code or not name:
        return None
    return f"{name.group(1)} ({code.group(1)})"


_APP_CACHE = {}        # serial -> (at, version, boot_id); dumpsys costs ~a second
_APP_TTL = 120         # installs only happen through prepare, which drops the entry


def _read_installs():
    try:
        with open(INSTALL_RECORDS) as f:
            data = json.load(f)
        return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def record_install(serial, apk=DEFAULT_APK, rep=None):
    """Remember what build went onto the emulator: the APK's version and
    commit, and the boot it was installed on (read-only instances lose the
    app on reboot, so a record from an older boot must not apply). A custom
    APK has no known revision, so it records a blank the row reads as an
    unknown commit rather than the default APK's."""
    try:
        built = apk_info() if apk == DEFAULT_APK else {}
        boot = adb(serial, "shell", "cat", "/proc/sys/kernel/random/boot_id", timeout=10).strip() or None
        recs = _read_installs()
        recs[serial] = {"version": built.get("version"), "commit": built.get("commit"),
                        "installed_at": time.time(), "boot_id": boot}
        os.makedirs(os.path.dirname(INSTALL_RECORDS), exist_ok=True)
        tmp = INSTALL_RECORDS + f".{os.getpid()}.tmp"
        with open(tmp, "w") as f:
            json.dump(recs, f, indent=2)
        os.replace(tmp, INSTALL_RECORDS)
    except Exception as e:
        rep and rep.log(f"could not record the install: {e}")
    finally:
        _APP_CACHE.pop(serial, None)


def installed_app(serial):
    """What build the emulator has: the device's own version, plus the commit
    the studio installed on this boot when that record still matches. A
    hand-installed app, a reboot, or a version the record does not explain
    all read as an unknown commit rather than a guessed one."""
    hit = _APP_CACHE.get(serial)
    if hit and time.monotonic() - hit[0] < _APP_TTL:
        version, boot = hit[1], hit[2]
    else:
        version = parse_dumpsys_version(adb(serial, "shell", "dumpsys", "package", APP, timeout=10))
        boot = None
        if _read_installs().get(serial):
            boot = adb(serial, "shell", "cat", "/proc/sys/kernel/random/boot_id", timeout=10).strip() or None
        _APP_CACHE[serial] = (time.monotonic(), version, boot)
    commit = None
    rec = _read_installs().get(serial) or {}
    if rec.get("boot_id") and rec["boot_id"] == boot and rec.get("version") == version:
        commit = rec.get("commit")
    return {"version": version, "commit": commit}


def _port_free(port):
    with socket.socket() as s:
        return s.connect_ex(("127.0.0.1", port)) != 0


def next_port():
    used = {port_of(s) for s in serials()}
    for port in range(CAPTURE_BASE, CAPTURE_BASE + 40, 2):
        if port not in used and _port_free(port) and _port_free(port + 1):
            return port
    raise RuntimeError("no free emulator port")


def log_path(port):
    return os.path.join(CACHE, f"capture-emu-{port}.log")


def emu_log_path(serial):
    """The emulator's own log for a studio-managed boot (scripts/emu.sh
    redirects each launch there; a fresh launch truncates it)."""
    state = os.path.join(os.environ.get("XDG_RUNTIME_DIR", "/tmp"), "bq-emu")
    return os.path.join(state, f"{serial}.log")


def readback_errors(log_text):
    """Screenshot-readback failures in an emulator log. Some boots come up
    with every readback failing (glReadPixels error 0x506); takes recorded
    on such a boot die with the video stream reset and, eventually, a
    segfault — so a boot is only trusted once a probe shot reads clean."""
    return [l for l in log_text.splitlines() if "glReadPixels" in l and "error" in l]


def _capture_readback_healthy(serial, rep=None):
    """One probe screenshot, then check the emulator's log for readback
    errors. A poisoned boot still returns pictures, so the log — not the
    image — is what judges it."""
    try:
        adb(serial, "shell", "screencap", "-p", "/sdcard/studio_probe.png", timeout=30)
    except Exception as e:
        rep and rep.log(f"readback probe failed: {e}")
        return False
    try:
        with open(emu_log_path(serial), errors="replace") as f:
            bad = readback_errors(f.read())
    except OSError as e:
        rep and rep.log(f"could not read the emulator log: {e}")
        return True                                    # fail open: never ground takes on tooling
    if bad:
        rep and rep.log(f"readback errors on this boot ({len(bad)}): {bad[0].strip()[-160:]}")
        return False
    return True


def _preserve_poisoned_log(serial):
    try:
        dst = os.path.join(CACHE, f"emu-poisoned-{serial}-{int(time.time())}.log")
        os.makedirs(CACHE, exist_ok=True)
        shutil.copyfile(emu_log_path(serial), dst)
        return dst
    except OSError:
        return None


def boot(port=None, cores=6, rep=None):
    """Start a capture emulator; returns its serial once Android has booted.

    A fresh boot takes one probe screenshot: a boot whose readback path is
    failing is rebooted once instead of recording a doomed take. An already
    running emulator is adopted as is — its log belongs to an older boot.
    """
    port = port or next_port()
    serial = f"emulator-{port}"
    if serial in serials():
        rep and rep.log(f"{serial} is already running")
        return serial
    if not 5650 <= port <= 5688 or port % 2 or not 1 <= cores <= 8:
        raise ValueError("capture ports must be even, 5650-5688; cores must be 1-8")
    for attempt in (1, 2):
        _boot_fresh(port, cores, rep)
        if _capture_readback_healthy(serial, rep):
            return serial
        kept = _preserve_poisoned_log(serial)
        rep and rep.log(f"{serial} failed its readback check (attempt {attempt})"
                        + (f"; log kept at {kept}" if kept else "")
                        + ("; rebooting once" if attempt == 1 else ""))
        try:
            stop(serial)
        except Exception as e:
            rep and rep.log(f"could not stop {serial}: {e}")
            break                                    # don't reboot onto a stuck emulator
        t0 = time.monotonic()
        while serial in serials():
            if time.monotonic() - t0 > 60:
                raise RuntimeError("The emulator didn't stop after its screen-capture check failed. Stop it, then try again.")
            time.sleep(1)
    raise RuntimeError("The emulator failed its screen-capture check twice, so it was stopped. Try again.")


def boot_failure(log_text, serial):
    """A short, human reason for a failed `scripts/emu.sh capture` run."""
    lines = [line.strip() for line in log_text.splitlines() if line.strip()]
    raw = next((line[7:].strip() for line in reversed(lines) if line.startswith("error: ")), "")
    m = re.search(r"only (\d+)MB RAM available, need ~(\d+)MB", raw)
    if m:
        have, need = (int(v) / 1024 for v in m.groups())
        return (f"Not enough free memory: {have:.1f} GB available, {need:.1f} GB needed "
                "so recordings stay smooth. Close another emulator or app, then try again.")
    if re.search(r"not booted after \d+s", raw):
        return "The emulator took too long to start. Stop it and try again."
    if "died while booting" in raw:
        return "The emulator stopped while starting. Try again."
    if "no X display" in raw:
        return "No display is available for the emulator graphics. Start Promo Studio from the desktop session."
    m = re.match(r"port (\d+) is held by pid \d+ \(([^)]+)\), not an emulator;", raw)
    if m:
        return f"Port {m.group(1)} is in use by {m.group(2)}, so the emulator can't start. Close it and try again."
    if raw:
        return raw
    return "The emulator did not start. Check the log for details."


def _boot_fresh(port, cores, rep=None):
    """One cold boot; raises when it fails."""
    serial = f"emulator-{port}"
    os.makedirs(CACHE, exist_ok=True)
    log = log_path(port)
    rep and rep.stage("boot", f"Starting {serial} ({cores} cores)", 0.02)
    # The shared launcher owns GPU setup, the boot lock and the RAM guard.
    with open(log, "w") as out:
        proc = subprocess.Popen(["bash", os.path.join(REPO, "scripts", "emu.sh"), "capture", str(port)],
                                env=dict(os.environ, EMU_CORES=str(cores), EMU_CAPTURE_SIZE="1440x3200"), stdout=out, stderr=subprocess.STDOUT)
    t0 = time.monotonic()
    try:
        while proc.poll() is None:
            if time.monotonic() - t0 > 300:
                proc.terminate()
                raise RuntimeError("The emulator took too long to start (over 5 minutes). Stop it and try again.")
            rep and rep.progress(min(0.95, (time.monotonic() - t0) / BOOT_SECONDS))
            time.sleep(0.5)
        if proc.returncode:
            raw = open(log).read()
            rep and rep.log(raw[-1500:])
            raise RuntimeError(boot_failure(raw, serial))
        adb(serial, "shell", "svc", "power", "stayon", "true")
        rep and rep.progress(1.0, f"{serial} booted in {time.monotonic() - t0:.0f}s")
        return serial
    finally:
        if proc.poll() is None:
            proc.terminate()
        proc.wait()


def prepare(serial, apk=DEFAULT_APK, rep=None):
    """Install the app (the studio's own APK is brought up to master first), compile it ahead of time, and wait for its first
    online launch to download the Quran page data (word timings come with the app)."""
    if port_of(serial) < CAPTURE_BASE:
        raise ValueError("test-pool emulators are managed by scripts/emu.sh; start a capture emulator")
    if apk == DEFAULT_APK:
        latest_apk(rep)
    if not os.path.exists(apk):
        raise RuntimeError("The release APK hasn't been built yet. Build it from the Emulators panel, then try again.")
    rep and rep.stage("install", f"Installing the app on {serial}", 0.02)
    out = adb(serial, "install", "-r", apk, timeout=600)
    if "Success" not in out:
        lines = [line.strip() for line in out.splitlines() if line.strip()]
        reason = lines[-1] if lines else "adb did not report why."
        raise RuntimeError(f"Could not install the app on {serial}. {reason}")
    record_install(serial, apk, rep)
    rep and rep.stage("compile", "Compiling the app ahead of time (smooth playback)", 0.35)
    adb(serial, "shell", "cmd", "package", "compile", "-m", "speed", "-f", APP, timeout=600)
    rep and rep.stage("pages", "First launch: downloading Quran page data", 0.6)
    adb(serial, "shell", "am", "start", "-n", f"{APP}/.MainActivity")
    t0 = time.monotonic()
    seen_cover = False
    while time.monotonic() - t0 < 240:
        time.sleep(2)
        adb(serial, "shell", "uiautomator", "dump", "/sdcard/ui.xml", timeout=20)
        xml = adb(serial, "shell", "cat", "/sdcard/ui.xml", timeout=10)
        if "Quran pages" in xml:
            seen_cover = True
        elif "exact phrase" in xml or "Al-Fatihah" in xml:      # home, past the cover
            rep and rep.progress(1.0, "app ready" + ("" if seen_cover else " (page data already present)"))
            return serial
    raise RuntimeError("The app didn't finish preparing within 4 minutes. Try Prepare app again.")


def stop(serial):
    if port_of(serial) < CAPTURE_BASE:
        raise ValueError("test-pool emulators are managed by scripts/emu.sh")
    adb(serial, "emu", "kill", timeout=10)


# ---------------------------------------------------------------- release APK

def _git(*args, timeout=15):
    """One git command in the repo, or None when git cannot answer."""
    try:
        r = subprocess.run(["git", *args], cwd=REPO, capture_output=True, text=True, timeout=timeout)
        return r.stdout.strip() if r.returncode == 0 else None
    except (OSError, subprocess.SubprocessError):
        return None


_FETCHED = [0.0]


def fetch_master():
    """Bring origin/master up to date; False when the remote cannot be reached."""
    _FETCHED[0] = time.monotonic()
    return _git("fetch", "--quiet", "origin", "master", timeout=60) is not None


def _refresh(max_age=60):
    """Fetch in the background when the last fetch is old: status never waits on the network."""
    if time.monotonic() - _FETCHED[0] > max_age:
        _FETCHED[0] = time.monotonic()
        threading.Thread(target=fetch_master, daemon=True).start()


def checkout_master():
    """Put APP_SRC at the latest master (fetched now; never an old one in silence)."""
    if not fetch_master():
        raise RuntimeError("could not fetch the latest master from origin: check the network and git access")
    if os.path.exists(os.path.join(APP_SRC, ".git")):
        ok = _git("-C", APP_SRC, "checkout", "--quiet", "--force", "--detach", REF, timeout=120)
    else:
        _git("worktree", "prune")                      # the cache was cleared under a registered checkout
        ok = _git("worktree", "add", "--quiet", "--force", "--detach", APP_SRC, REF, timeout=300)
    if ok is None:
        raise RuntimeError(f"could not check out {REF} in {APP_SRC}")


def gradle_version():
    """Master's app version as `name (code)`, e.g. `0.12 (13)`, or None."""
    text = _git("show", f"{REF}:app/build.gradle.kts") or ""
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    code = re.search(r'versionCode\s*=\s*(\d+)', text)
    if not name or not code:
        return None
    return f"{name.group(1)} ({code.group(1)})"


# What a rebuild of the app reads: a commit that touches none of these did not change the app.
APP_PATHS = ("app", "data", "gradle", "baselineprofile", "build.gradle.kts", "settings.gradle.kts", "gradle.properties")


def _version_code(version):
    m = re.search(r"\((\d+)\)", version or "")
    return int(m.group(1)) if m else None


@functools.lru_cache(maxsize=64)
def _compare_build(version, commit, head, head_version):
    """build_check for one (take build, master) pair; master is part of the key, so it refreshes when master moves."""
    out = {"state": "unknown", "behind": None, "changes": []}
    if commit and _git("cat-file", "-e", f"{commit}^{{commit}}") is not None and head:
        out["behind"] = int(_git("rev-list", "--count", f"{commit}..{head}", "--", *APP_PATHS) or 0)
        out["state"] = "older" if out["behind"] else "current"
        if out["behind"]:
            log = _git("log", "-n", "6", "--format=%s", f"{commit}..{head}", "--", *APP_PATHS)
            out["changes"] = [l for l in (log or "").splitlines() if l]
        return out
    a, b = _version_code(version), _version_code(head_version)
    if a is not None and b is not None and a != b:
        out["state"] = "older" if a < b else "current"       # a newer build than this checkout is not a warning
    return out


_HEAD = [0.0, None, None]


def _head():
    """Master's short commit and app version, re-read every few seconds (the video list asks per video)."""
    if time.monotonic() - _HEAD[0] > 5:
        _HEAD[:] = [time.monotonic(), _git("rev-parse", "--short=9", REF), gradle_version()]
    return _HEAD[1], _HEAD[2]


def build_check(build):
    """How a take's app build compares with the app as it is on master.

    `build` is what the take recorded ({version, commit}) or None for a take
    from before builds were tracked. State: `older` (the app has changed since
    — warn), `current`, `unknown` (the build is recorded but cannot be ordered:
    a hand-installed app has no commit, or the commit is not in this checkout),
    or `untracked` (nothing recorded). `behind` counts app commits since,
    scoped to the paths a rebuild reads, so studio-only commits never warn."""
    head, head_version = _head()
    build = build or {}
    out = {"take": {"version": build.get("version"), "commit": build.get("commit")},
           "current": {"version": head_version, "commit": head}}
    if not build.get("version") and not build.get("commit"):
        return {**out, "state": "untracked", "behind": None, "changes": []}
    return {**out, **_compare_build(build.get("version"), build.get("commit"), head, head_version)}


def apk_info():
    """Everything the editor shows about the release APK: which version and
    commit the file on disk came from, and where master is now.

    A studio build leaves a sidecar (APK_SIDECAR) recording its exact
    revision; an APK built by hand in APP_SRC is dated by its mtime instead
    (`exact` is False, and the commit is the newest one older than the file).
    It is up to date when no commit since touches what a rebuild reads."""
    _refresh()
    head_full = _git("rev-parse", REF)
    info = {"path": DEFAULT_APK, "exists": False, "version": None, "commit": None,
            "commit_message": None, "built_at": None, "size_bytes": None, "exact": False,
            "head_version": gradle_version(), "head_commit": _git("rev-parse", "--short=9", REF),
            "head_commit_message": _git("log", "-1", "--format=%s", REF), "up_to_date": False}
    try:
        st = os.stat(DEFAULT_APK)
    except OSError:
        return info
    info.update(exists=True, built_at=st.st_mtime, size_bytes=st.st_size)
    try:
        side = json.load(open(APK_SIDECAR))
        fresh = (side.get("mtime_ns") == st.st_mtime_ns and side.get("size_bytes") == st.st_size) or \
                (abs(float(side.get("built_at", 0)) - st.st_mtime) < 0.01 and side.get("size_bytes") == st.st_size)
    except (OSError, ValueError):
        side, fresh = {}, False
    if fresh:
        info.update(version=side.get("version"), commit=side.get("commit"),
                    commit_message=side.get("commit_message"), exact=True)
        full = side.get("commit_full") or ""
    else:
        before = _git("log", "-1", f"--before={int(st.st_mtime) + 1}", "--format=%H%x00%h%x00%s", REF)
        if before and "\x00" in before:
            full, short, msg = before.split("\x00", 2)
            info.update(commit=short, commit_message=msg)
        else:
            full = ""
    if info["exact"] and info["commit"] and head_full:      # an estimate is never trusted
        info["up_to_date"] = head_full == full or \
            _git("rev-list", "--count", f"{full or info['commit']}..{REF}", "--", *APP_PATHS) == "0"
    return info


def _find_jdk21():
    """A JDK 21 home for Gradle, mirroring scripts/android_env.sh."""
    candidates = [os.environ.get("JAVA_HOME") or ""]
    java = shutil.which("java")
    if java:
        try:
            home = os.path.dirname(os.path.dirname(os.path.realpath(java)))
            candidates.append(home)
        except OSError:
            pass
    candidates += ["/usr/lib/jvm/java-21-openjdk", "/usr/lib/jvm/java-21-openjdk-amd64",
                   os.path.expanduser("~/.local/share/android-dev/jdk-21")]
    for home in candidates:
        exe = os.path.join(home, "bin", "java")
        if not home or not os.path.isfile(exe):
            continue
        try:
            out = subprocess.run([exe, "-version"], capture_output=True, text=True, timeout=10)
            if re.search(r'version "21', (out.stderr or "") + (out.stdout or "")):
                return home
        except (OSError, subprocess.SubprocessError):
            continue
    return None


def build_apk(rep=None):
    """Build the release APK from the latest master; returns its path. One
    build at a time: two would share APP_SRC."""
    os.makedirs(CACHE, exist_ok=True)
    with open(os.path.join(CACHE, "app-build.lock"), "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        return _build_apk(rep)


def latest_apk(rep=None):
    """DEFAULT_APK, rebuilt first when master has moved past it."""
    fetch_master()                       # offline: build_apk below says so if a build is needed
    return DEFAULT_APK if apk_info()["up_to_date"] else build_apk(rep)


def ensure_latest(serial, rep=None):
    """Put the latest master's app on `serial` unless it already has it."""
    fetch_master()
    installed = installed_app(serial)
    if installed["commit"] and build_check(installed)["state"] == "current":
        return
    _HEAD[0] = 0.0
    prepare(serial, DEFAULT_APK, rep)


def _build_apk(rep=None):
    """`./gradlew assembleRelease` in APP_SRC at the latest master.

    Gradle runs with JDK 21 resolved like scripts/android_env.sh, because the
    server's environment cannot be assumed to have it. Interesting output
    lines stream to the job log while a time-based estimate fills the bar,
    since Gradle stays quiet for minutes during Kotlin compilation."""
    java_home = _find_jdk21()
    if not java_home:
        raise RuntimeError("JDK 21 is required to build the APK, and none was found "
                           "(JAVA_HOME, java on PATH, /usr/lib/jvm, ~/.local/share/android-dev)")
    env = dict(os.environ, JAVA_HOME=java_home,
               PATH=os.path.join(java_home, "bin") + os.pathsep + os.environ.get("PATH", ""))
    android_home = env.get("ANDROID_HOME") or env.get("ANDROID_SDK_ROOT") or os.path.expanduser("~/Android/Sdk")
    env["ANDROID_HOME"] = env["ANDROID_SDK_ROOT"] = android_home
    rep and rep.stage("build", "Fetching the latest master", 0.0)
    checkout_master()
    rep and rep.stage("build", "Building the app from master", 0.02)
    proc = subprocess.Popen(["./gradlew", "assembleRelease", "--console=plain"], cwd=APP_SRC, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    lines: queue.Queue = queue.Queue()
    reader = threading.Thread(target=_drain_lines, args=(proc.stdout, lines), daemon=True)
    reader.start()
    t0, tail = time.monotonic(), []
    try:
        while proc.poll() is None:
            _forward_build_lines(lines, tail, rep)
            elapsed = time.monotonic() - t0
            rep and rep.progress(min(0.95, 0.02 + 0.93 * elapsed / BUILD_SECONDS))
            time.sleep(0.5)
    finally:
        if proc.poll() is None:                       # cancelled: the job runner kills our group next
            proc.terminate()
        reader.join(timeout=5)
    _forward_build_lines(lines, tail, rep, final=True)
    if proc.returncode:
        raise RuntimeError("build failed:\n" + "\n".join(tail[-12:])[-800:])
    st = os.stat(DEFAULT_APK)
    side = {"version": gradle_version(), "commit": _git("-C", APP_SRC, "rev-parse", "--short=9", "HEAD"),
            "commit_full": _git("-C", APP_SRC, "rev-parse", "HEAD"),
            "commit_message": _git("-C", APP_SRC, "log", "-1", "--format=%s"),
            "built_at": st.st_mtime, "mtime_ns": st.st_mtime_ns, "size_bytes": st.st_size}
    tmp = APK_SIDECAR + f".{os.getpid()}.tmp"
    with open(tmp, "w") as f:
        json.dump(side, f, indent=2)
    os.replace(tmp, APK_SIDECAR)
    rep and rep.progress(1.0, "APK ready")
    return DEFAULT_APK


def _drain_lines(stream, out):
    try:
        for line in stream:
            out.put(line.rstrip())
    finally:
        out.put(None)


def _forward_build_lines(lines, tail, rep, final=False):
    while True:
        try:
            line = lines.get_nowait()
        except queue.Empty:
            return
        if line is None:
            if final:
                return
            lines.put(None)
            return
        tail.append(line)
        if rep and (line.startswith("> Task ") or "FAILED" in line or line.startswith("e: ") or "error:" in line.lower()):
            rep.log(line if len(line) < 300 else line[:300] + "…")


_SHOTS = {}


def screenshot(serial, width=360, max_age=0.8):
    """Small JPEG of the emulator's screen, cached briefly (several viewers poll it)."""
    hit = _SHOTS.get(serial)
    if hit and time.monotonic() - hit[0] < max_age:
        return hit[1]
    png = subprocess.run(["adb", "-s", serial, "exec-out", "screencap", "-p"], capture_output=True, timeout=8).stdout
    if not png.startswith(b"\x89PNG"):
        raise RuntimeError("no screenshot")
    from PIL import Image
    im = Image.open(io.BytesIO(png)).convert("RGB")
    im = im.resize((width, round(im.height * width / im.width)), Image.BILINEAR)
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=78)
    _SHOTS[serial] = (time.monotonic(), buf.getvalue())
    return buf.getvalue()
