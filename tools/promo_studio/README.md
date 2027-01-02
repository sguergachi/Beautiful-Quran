# Promo studio

Short intro videos of the app, made of three things: a real recording of
the Android app (sound included), a Pixel 10 model, and a slow blurred
background. A timeline cuts the recording and keyframes the camera, the
phone and the background. Make as many as you like; each video is one JSON
spec in `specs/`.

```bash
cd tools/promo_studio
python3 studio.py emu boot            # the capture emulator (6 cores, see below)
python3 studio.py emu install         # builds the latest master if needed, then installs it
python3 studio.py serve               # editor at http://127.0.0.1:8765/
```

For another device on the same LAN, run `python3 studio.py serve --host 0.0.0.0`
and open `http://<this computer's LAN IP>:8765/`. The default bind remains localhost.

In the editor: pick or create a video on the left, set what the app plays
(Recording tab) and the look (Look tab), press **Record take**, then edit on
the timeline and **Export…** (Ctrl+E). Every change is undoable (Ctrl+Z /
Ctrl+Shift+Z) and saved as you go. Recording settings changed since the take
carry a gold dot until the next recording is submitted. Exports land in
`~/Videos/beautiful-quran-promo/` (`BQ_PROMO_OUT`); takes, plates and
downloads are cached in `~/.cache/bq-promo/` (`BQ_PROMO_CACHE`), never `/tmp`.

Without the editor:

```bash
python3 studio.py list                     # every spec, and whether it has a take / video
python3 studio.py make 03-baqarah-alafasy-royal-repeat   # record if needed, then export
python3 studio.py capture all --force      # re-record every take
python3 studio.py render all               # export every video
python3 studio.py render SPEC --format hevc --quality balanced --scale 0.667 --fps 30 --audio 128
python3 studio.py still SPEC 12.5 f.png    # one exact frame
python3 timeline.py SPEC                   # when each verse and repeat happens in the video
```

## The app is always the latest master

Whatever branch the studio itself runs from, the app is built from
`origin/master` in its own checkout (`~/.cache/bq-promo/app-master`). Before a
recording, and on **Prepare app**, the studio fetches, rebuilds if an app
commit has landed since, and reinstalls. So a take can start with a few
minutes of building, and a redesigned app screen can stop the recorder until
`capture.py` learns it.

## Idle emulators

A capture emulator holds 3-4 GB, so the studio stops any that has had no job
for 15 minutes (`BQ_PROMO_EMU_IDLE_MIN`, 0 to keep them). Recording without one
starts it and installs the app first. The test pool's emulators are never
touched.

## Agents (MCP)

The studio server answers MCP at `http://127.0.0.1:8765/mcp` (streamable HTTP),
so agents work on the same videos while you have the editor open:

```bash
claude mcp add --transport http promo-studio http://127.0.0.1:8765/mcp
codex mcp add promo-studio --url http://127.0.0.1:8765/mcp
```

Agents see which video you have open, your playhead and selection; edit specs;
look at exact frames; and start recordings and exports. An edit appears in your
editor within a second as an undo step (Ctrl+Z takes it back), and the version
it replaced stays in the history. If you were editing at the same moment, both
changes are kept and yours wins where they touch the same field. Anything that
can reach the editor can use `/mcp`, so think of that before `--host 0.0.0.0`.

## The pieces

| File | Role |
|---|---|
| `capture.py` | Drives the real app and recording sequence, prepares display/status/audio settings, and conforms each take. |
| `capture_host.py` | Captures authenticated emulator frames and PCM with shared timestamps; hardware-encodes native 2K picture and stores FLAC sound. |
| `recording.py` | Runs the ordered screen sequence, chapter routes and repeat picker on camera. |
| `compose.py` | The compositor: each frame is a pure function of (spec, t). Used by export, stills and the editor's exact frame. |
| `formats.py` | Export formats, qualities, sizes, frame rates and sound; the file each export writes. |
| `anim.py` | Keyframe evaluation and the edit's time mapping (the editor mirrors it). |
| `phone.py` | Draws the Pixel 10 front (aluminium rim, glass, punch-hole, keys) at the take's resolution. |
| `library.py`, `backgrounds.json` | Background footage (Pexels) and the blurred, seamless plates made from it. |
| `timeline.py` | Verse and repeat times in video seconds, from the app's own timing data. |
| `mcp.py` | The MCP tools for agents, and what they share with the open editor. |
| `server.py`, `editor-app/` | Local Python API and the React + TypeScript + Tailwind editor. |
| `emus.py`, `report.py` | Shared emulator launcher and structured job progress. |
| `spec.py` | Spec defaults and validation. |
| `test_studio.py`, `editor-app/tests/` | Offline regressions: spec migration, Python/TypeScript geometry parity, edit operations, playback lifecycle, cuts, audio, persistence, job scheduling and cancellation. |

## Running and checking the editor

`studio.py serve` installs frontend dependencies if needed, builds changed
sources, and serves everything on localhost. Node 22.18+ is needed for the
TypeScript tests. During frontend development, run the Python server and
`npm --prefix editor-app run dev` (Vite proxies API/media requests to it).
`serve --no-build` serves the last production build.

From the repository root:

```bash
python3 -m unittest discover -s tools/promo_studio -p 'test_*.py'
npm --prefix tools/promo_studio/editor-app test
npm --prefix tools/promo_studio/editor-app run build
```

[Performance measurements and implementation notes](../../docs/PROMO_STUDIO_PERFORMANCE.md)
cover preview cadence, API latency and export throughput. Exports default to
four background workers with bounded FFmpeg pools, preserving full output
resolution and motion blur. The CLI's `--workers` can override that budget.

## Playback: no hitches, no shimmer

The preview is built so playback never stutters, drifts or flashes, and slow
camera moves stay still:

- **The sound leads.** The take's sound is fetched once and decoded to PCM
  (`state/sound.ts`); play schedules one Web Audio buffer source per piece at
  its video time, sample-exact through cuts and gaps. Nothing seeks while
  playing. The playhead runs on the wall clock eased onto the sound card's
  clock, so picture and sound cannot part. The `<audio>` element is only the
  fallback while the decode lands (or without Web Audio).
- **The picture starts first.** Play lands the recording on the playhead,
  starts it, holds the playhead until frames flow (a cold decoder can take
  most of a second), then schedules the sound for the frame on screen. A
  split that carries straight on never seeks; a real jump cut seeks the light
  copy, which has a keyframe every half second.
- **The background never blinks.** Its loop is eased with the playback rate
  while playing (a seek blanks a plate for frames); a plate still seeking
  keeps showing its last frame.
- **One GPU pass draws the scene** (`lib/glpreview.ts`): background (plus any
  extra blur, as compose.py does it), shadow, screen and bezel with the same
  matrices as the exporter, in one WebGL2 pass at their exact sub-pixel
  places, every texture mipmapped. A browser compositor shrinks a
  1440 x 3200 recording with plain bilinear filtering, so its text shimmers
  as the camera eases, and a DOM phone is snapped apart from the canvas
  behind it; neither happens here. Videos upload only when they present a new
  frame. Without WebGL2 the canvas path in `lib/render.ts` takes over.
- **A light copy of the take** (`preview.py`): the same frames on the same
  60 fps clock, area-scaled to 1600 tall (`preview.mp4` beside `clip.mp4`),
  made in the background on first open and never while a take is recording.
  The full recording plays until it lands; exports always use the full one.

`window.__promo` exposes the clock, media and sound for the browser console.

## Export

**Export…** opens the export settings. They are the editor's own,
remembered between sessions, and every export uses them (including
**Export all with a take**):

| Format | For | Quality maps to |
|---|---|---|
| MP4 · H.264 | Everywhere: social, messaging, slides (default) | CRF 11 / 14 / 18 / 23 |
| MP4 · HEVC (H.265) | About half H.264's size; tagged `hvc1` for Apple | CRF 15 / 18 / 22 / 27 |
| MP4 · AV1 | The smallest files, 10-bit (no banding in the blur) | SVT-AV1 CRF 20 / 26 / 32 / 38 |
| WebM · VP9 + Opus | Web pages, every browser | CRF 18 / 24 / 31 / 37 |
| MOV · ProRes 422 + PCM | An editing master (Final Cut, Premiere, Resolve) | HQ / 422 / LT / Proxy |
| GIF | A silent loop; 10, 20 or 25 fps (whole 1/100 s delays) | 256 / 256 / 192 / 128 colours |

Quality is Best / High / Balanced / Small, in that order. **Resolution** is
2×, 1⅓×, 1×, ⅔, ½ or ⅓ of the aspect's 1080 base. **Frame rate** is the
video's own or 60/50/30/25/24 fps. **Sound** is AAC 128 to 320 kbps, Opus
(WebM, up to 256), PCM (ProRes) or none. The panel estimates the file size
(roughly; busy motion makes bigger files), shows the file it will write and
lists this video's earlier exports to open or download (handy from another
device on the LAN).

**Render with** picks where the frames are made: **Auto** (default) uses the
NVIDIA GPU when it works and falls back to the CPU with the reason shown,
**GPU** refuses to run without it, **CPU** is the original path and the picture
reference. On the GPU every frame is composited by `gpu_compose.py` (the same
maths as `compose.py`, within 1–2 of 255 levels) and H.264 / HEVC are encoded by
NVENC too; the other formats take the GPU's frames and use their CPU encoder.
A 151 s 4K 60 fps video with camera moves took 144 s instead of 70 minutes. One-time setup:
`tools/promo_studio/setup_gpu.sh` (a venv with CuPy; render jobs re-exec into
it, see `gpu_env.py`). NVENC files run a little larger than x264's at the same
look (quality maps CRF + 8 for H.264, + 6 for HEVC, calibrated by SSIM).

Under **Exports of this video**, each file has Open, Download and **Delete**.
Delete asks for confirmation in its row, then permanently removes only that
export. The file count and total size update immediately; the take and edit
stay available. A queued/running export owns its destination until it finishes.
If a file has been replaced since the list loaded, Refresh loads the new
version before it can be deleted. Finished jobs stop linking to deleted files.

Each kind of export gets its own file, `<name>[-720p][-30fps].<ext>`, so a
small copy never replaces the full-size master; exporting the same kind
again replaces it. Presets: Social (H.264 1×), Small (720p 30 fps), Web
(AV1), Edit master (ProRes HQ), GIF (540p 25 fps).

Long work runs in separate processes. **Jobs** shows stages, live progress,
logs, cancellation and completed video links. Captures count recorded
seconds; exports count rendered frames. Jobs use a snapshot of the edit you
submitted, so later changes apply to the next job. The server persists its
queue and reattaches running jobs after a restart; a failed job leaves the
editor available. Cancelling a waiting job leaves a running take alone.

Drag the separators to resize the video list, preview/timeline and inspector;
double-click to reset. Preferred pane sizes persist across visits and fit the
available window. At 1,000 CSS pixels wide or less, the video list and inspector
open one at a time over the canvas; their top-bar buttons or the backdrop close
them. Toolbars wrap, and a tall timeline leaves room for the preview and playback
controls. Narrow inspector fields stack their labels above the controls.
The ruler scrubs
with pointer capture and scrolls at its edges. Shift-drag selects several
keys, which can move, copy, paste or delete together. **?** lists shortcuts.
**Fit** stays active while extending or shortening an edit and while resizing
panes or timeline labels. Its highlighted button keeps the whole edit visible;
click it again, move the zoom slider or Ctrl-scroll to return to manual zoom.

[Studio UI review](../../docs/PROMO_STUDIO_UI_REVIEW.md) records the clipping
fixes and the desktop, narrow-window and zoom-equivalent review matrix.

## Videos

Use **+** to create a video, or the actions beside a video to duplicate,
rename or delete it. These actions open an inline form in the video list;
Enter submits and Escape cancels. Errors stay beside the form. A duplicate
gets its own title and copies the latest saved edit. Rename changes the
visible title with undo support for the open video; its file name stays stable
so exports and queued jobs retain their identity. Delete asks for confirmation
and keeps the current edit visible if the request fails. Takes and exported
files remain on disk; remove an exported file from Export separately.

Search matches titles, chapter names, reciter names and themes, including
unaccented transliteration such as `rahman`. Clear search restores the list.
The footer shows the number of matching videos.

Export, Jobs, Emulators and Shortcuts keep keyboard focus inside their drawer;
Tab and Shift-Tab cycle through its controls, and Escape returns to the opener.
The editor behind it is inactive. Menus support the arrow keys, Home and End.
Space activates a focused button, and editing shortcuts do not alter the
timeline while a drawer, menu or video form is in use.

## Contextual inspector

The inspector follows deliberate editing actions:

| Action | Focused controls |
|---|---|
| Select or trim a recording clip; split at the playhead | That clip's source in/out, duration, navigation, split and delete |
| Select one or several animation keys | Exact key time/value and easing, or shared easing for a selection |
| Click a property lane label or scrub its lane | The matching Camera, Phone or Background animation group |
| Click Sound, scrub its lane or drag a fade | Gain and fades |
| Click the phone or background in the preview | Its appearance controls |
| Drag/zoom the preview; Alt-drag/Alt-scroll the phone | Camera or phone motion |
| Click outside the preview frame | Canvas |
| Click the Recording lane label, or choose Take contents from the verse menu | The recording's chapter, reciter and screen sequence |

The context label above the controls explains what is being edited. **All
Animate / Recording / Look** restores that tab's complete controls; the tabs
remain available for manual navigation. Playback, normal ruler scrubbing,
autosaving and field edits do not retarget the inspector. Context is temporary
and does not become part of the video spec.

Desktop panes reveal after a drag ends; wheel gestures wait for a short idle
pause, and a newer manual choice takes precedence. At 1,000 px or narrower,
timeline gestures prepare the relevant controls while keeping the timeline
exposed. Open them with **Inspector**, **Ctrl .**, the selection readout, or
Tools → Inspect selection. Explicit lane-label and preview-object clicks open
their controls directly.

## Look

The Look tab starts with **Canvas**, then **Background**, **Phone**, and **Sound**.
Canvas comes first because its aspect and frame rate define the whole video.
Background choices use their names and show which one is selected. Under
**Image**, Blur, Brightness, Saturation, and Vignette shape the background;
**Movement** holds Motion speed and Parallax. Blur reaches **0** for a sharp
background. This is separate from Canvas's Motion blur, which softens camera
movement in exports.

Blur and Brightness share their properties with Animate. Without keys they
set the whole video; with keys they show the value at the playhead and edits
add or update that key. The hints identify animated values. Phone groups its
colour, size, and shadow beneath a whole-phone appearance preview. It follows
the take at the playhead, without camera crops, and shows the selected bezel
even before a take exists. Canvas holds the video name, aspect, frame rate, and
camera motion blur. Sound keeps gain and both fades together.

## Takes: the real app, its real sound

**Which app a take shows.** Each take's `meta.json` records the app build it was
recorded with (`build`: version and, when the Studio installed it, the commit).
The editor compares that with the app now (`emus.build_check`, against `HEAD`):
`older` when app commits (scoped to the paths a rebuild reads, so Studio-only
commits never count) have landed since, `current`, `unknown` (a hand-installed
app with the same version, or a commit this checkout lacks) or `untracked` (a
take from before this was recorded). An `older` take is flagged on the preview,
in the Recording tab (with what changed), in the Export panel and in the video
list; `Record again` retakes it with the latest master, rebuilding and
reinstalling the app first when needed.

A take is the Android app playing, recorded at 1× through the SDK's
authenticated, loopback-only EmulatorController frame and PCM streams.
Picture and sound retain their emulator host timestamps in one file; nothing
is laid in from EveryAyah afterwards. The emulator still runs `-no-audio`,
so nothing plays through the host's speakers. Preparation verifies full media
volume; the old shell volume command silently left it at one-third volume.

**Recording → Record take → Resolution** chooses **1080p** (1080×2400) or **2K**
(1440×3200). New 2K takes use native framebuffer pixels; the recorder rejects
a smaller framebuffer. Resolution is part of the take identity, so switching
to 2K preserves old 1080p takes. Old recordings need recording again to replace
clipped status icons; changing a mockup cannot recover missing source pixels.

The host currently needs an NVIDIA GPU with working **H.264 NVENC**. Its
encoder is checked before on-camera navigation. The first recording installs
the pinned `requirements-capture.txt` dependencies into
`~/.cache/bq-promo/capture-venv`; it does not change system Python packages.
RGBA frames go straight to the hardware encoder, and PCM is stored as FLAC.
The 60 fps editing copy is hardware encoded too, avoiding a long CPU conform.

Capture preparation uses the Android Pixel display profile, with its camera
path centred for the wider framebuffer. The frame uses measured display
corners and retains the actual camera cutout once. The full status-bar layer,
including the clock, Wi-Fi and battery, is captured rather than reconstructed.

**Recording → Take contents** defines the whole recording in one flow. Pick a
chapter and reciter, add screens in order, then configure its final Recitation
or Hold final screen step. App appearance is a collapsed group; **Fine trim &
cuts** keeps source-second trims and splits available below the record button.
There is no separate Take starts control or Edit verse range.

- **Add screen** lets you add, remove and reorder up to
  24 steps: opening ceremony, Home/chapter list, open chapter, chapter header,
  Settings, root word viewer, repeat settings, or a wait on the current screen.
  Each step has a 0–30 s hold after arrival. Navigation is part of the take.
  The ceremony launches the app on camera and plays in full, then holds Home.
  Open chapter can tap the chapter list, search by name, or open the verse
  directly. Root steps choose a word position and need Scroll + Arabic/Both.
- In the final **Recitation** step, choose **Start verse**, **Stop verse** and
  **Pause before (s)** (default 1 s). Choosing a range includes whole verses,
  makes its start verse the recording origin, and retains the opening screens.
  It replaces precise cuts with one continuous piece. The timeline's verse
  +/− actions still preserve interior cuts and reuse existing footage when
  possible. A matching recording is needed if the start verse changes.
- **Go to the verse** (shown when a chapter is opened from the list or its
  header is shown, so the reader starts at the top) chooses how the take
  travels to the start verse: **Scroll** swipes down the page as a reader
  would (planned glides, then a slow placement), **Ayah rail** scrubs the
  rail at the page's edge so the page jumps there, **Jump** cuts via Home
  and a direct link. Before recording, playback is parked in another
  chapter so a tapped chapter opens at its heading rather than its saved
  place. Chapter header steps scroll within the open reader and retain that
  position for the next step, including repeated headers. When the header is
  the first step, it is ready before capture begins. Scroll and Ayah
  rail stop with an error if the verse cannot be reached, rather than silently
  taking a detour through Home. Scroll layout only; Mushaf always jumps.
- **Repeat** offers Off, One verse or Range. Range uses the same Start/Stop
  fields; **Play for (s)** controls repeated playback duration. The picker
  can be shown as a screen step or configured before capture. Repeated verse
  markers wrap at the endpoint using the app's reviewed tail.
- Choose **Screens only** to finish on the final screen. Start verse then
  selects the page for reader/root/repeat steps; Final hold and Minimum (s)
  control the ending. These recordings have no verse markers and do not need
  an audio onset to conform. Select a timeline clip for precise source trims;
  Fine trim & cuts also lists every piece together.
- Playback starts from the app's own controls, not `?play=true`: that deep
  link reloads the reader, which crossfades and re-scrolls the page right as
  the recitation starts. Other verses tap their first word; if it cannot be
  identified, an exact deep link is the fallback. A configured repeat resumes
  its cued queue so playing verse 1 cannot clear its bounds.
- Recording time counts the screens already filmed; it does not add the
  opening a second time as recitation. The requested recitation duration and
  the edit's final out point are both covered.
- The recitation's start is measured in the recording's own audio after the
  playback request. `meta.lead` locates it on the take clock, including every
  opening step; verse markers and fades use this offset. **Use whole take**
  includes the full sequence when an existing short edit ends during it.
- The real status bar shows a fixed 9:41 clock, Wi-Fi and full battery.

Smoothness comes from the emulator. The **Emulators** panel lists running
instances with their core count, app state, current job and a live screen.
Start another, prepare its app, then choose it in **Recording** (or leave
**Any free emulator** selected). Captures queue per emulator and shared take;
exports run one at a time. Recording and export do not overlap on the host,
so exports cannot steal frame time from a take.
Use six cores and record one take at a time for the smoothest animation.
Parallel takes work, but compete for the host's CPU and GPU.

Capture instances reuse the pool's golden AVD, through
`scripts/emu.sh capture PORT` with `EMU_CORES=6`. The existing boot lock,
GPU setup and RAM guard apply; no extra AVD is created. A native 1440×3200
framebuffer cold-boots with density 560: loading the old snapshot would restore
its 1080p framebuffer. The test pool keeps its existing snapshot behavior.
The capture endpoint requires the SDK's local token. Each read-only boot
needs **Prepare app** once. Stop spare instances in the panel when done.
Emulators on other ports (such as T3 Code's device preview) are listed as
**external**; the studio never records on or stops them.

The emulator emits a frame when the screen changes. Take metadata separates
average capture rate (including still holds), median active cadence, and
the 90th-percentile active frame interval; gaps of 200 ms or more are still
holds. These describe recorded cadence, not a promise of 60 unique frames
per second. The output is conformed to 60 fps by repeating frames. The
recorder closes with SIGTERM and flushes both streams even when the studio
was launched in the background with SIGINT ignored.

Takes are keyed by what they record (reciter, chapter, ayah, theme, layout,
view, text size, resolution, ordered steps/holds, final wait and repeat choice). The
default empty sequence keeps existing take keys. Camera/background edits and
recording duration share the same take; changing the sequence needs a new one.

## What the app shows off

- **Repeats.** When a reciter repeats words, the repeated pass inks in orange
  (`timeline.py` and the editor's Repeats track show when). Word
  times come with the app.
- **Tarjīʿ.** Held, pulsing notes make the active word's glimmer shimmer.
  Nightfall and Royal green only (Paper has no glint colour). Good moments:
  the close of 1:7 (Hani and Alafasy), Hani 2:16's closer, Hani 4:145.
- Good repeat verses: Alafasy 2:14, 28:9, 4:141, 9:50; Hani 2:16, 55:26 (the whole verse twice), 55:27, 95:6, 67:22.

## The timeline

Lanes keep a 24 px empty gutter before 0 s, so keys and clip edges dragged to
the start stay clear of the labels. Every number field scrubs: drag across
it to change the value (Shift ×10, Alt ×0.1; one undo step per drag), click
to type.

- **Recording** track: the take, cut into pieces with optional gaps.
  **S** (or ✂ Split) splits at the playhead, **Delete** removes the selected
  piece, dragging a piece's edges trims it. Trimming the left edge leaves a
  gap before the clip: its end, later clips, animation keys, total duration,
  and Fit scale stay in place. Pull left into that gap to restore footage;
  the edge stops at the preceding clip (or video start). Gaps show only the
  background and play no recording audio in both preview and export. Source
  in fields use the same trim behavior. Splitting retains an existing gap
  before the first half. The sound is cut with the
  picture (8 ms fades at each cut, so no clicks). In the spec:
  `"edit": [{"in": 0.0, "out": 12.4}, {"in": 15.0, "out": 21.0}]`, in take
  seconds, with optional `"gap": 2.0` on a piece for two video seconds before
  it; by default the take opens 1 s before recitation, or with the chosen
  screen sequence and final wait.
- **Sound**: the take's waveform through your cuts, shaped by the fades.
  Drag a fade's gold handle to set its length (it rounds to 0.05 s; hold
  Alt for no rounding); double-click a handle to remove the fade. The fade
  in starts with the first sound, not over the take's silent lead second,
  and the fade out ends with the video. The preview plays the gain and the
  fades as the export does (the export also normalises to −16 LUFS).
- **Verses** and **Repeats**: where each verse and each repeated word falls,
  mapped through your cuts. Click one to jump there. The **−** / **+** on
  the Verses label remove or add a whole verse at the end, keeping interior
  cuts. Its menu opens Take contents, where the Recitation step sets a
  continuous Start/Stop range. A changed start verse needs a matching take;
  extending past the take's end asks for Record full range.
- **Property lanes**, one per property, in three groups (click a group to
  fold it; folded, its keys share one lane):

  | Group | Properties |
  |---|---|
  | Camera | Zoom (1 = whole frame), Pan X / Pan Y (the point of the frame the camera centres on, 0–1), Rotate |
  | Phone | Phone X / Phone Y (offset, shares of the frame), Phone scale, Phone tilt |
  | Background | Blur (output pixels), Brightness (− towards black, + towards white) |

  A property with no keys is one value for the whole video. ◆ adds or
  removes a key at the playhead; once a property has a key, changing it (in
  the Animate tab or on the picture) keys it at the playhead. Drag keys to
  retime them (they snap to the playhead, other keys, cuts and verse starts;
  hold Alt not to snap); double-click a lane to add a key there. A selected
  key has a time, a value and an ease (`hold` is a cut); [ and ] jump
  between keys. In the spec: `"tracks": {"zoom": [{"t": 0, "v": 2.2},
  {"t": 2.5, "v": 1, "ease": "inOutCubic"}]}` and static values in `props`.

On the picture: drag to pan, scroll to zoom, Shift-scroll to rotate, Alt-drag
and Alt-scroll to move and scale the phone. **Key camera** (K) keys zoom and
pan at the playhead; **Push in** / **Pull back** / **Punch in** key a move
to the active verse (zoomed so the screen spans the frame's width) and back.
Playback, editing, camera actions and timeline zoom share one aligned toolbar.
Narrow panes collect camera actions under **Camera**, then editing actions
under **Tools**; the toolbar keeps one row as panes are resized.
Ctrl-scroll zooms the timeline; **Fit** shows the whole video; drag the
divider above the timeline to trade picture for lanes. Ctrl+C / Ctrl+V copy
the selected key and paste it at the playhead. **? Shortcuts** (or `?`) lists
every key. Edits save as you go (Ctrl+S saves now); exports, stills and
switching videos save first, and a failed save is shown and retried from the
save status.

Zoom and phone scale ease in log space, so a 1 → 4 zoom feels even. Fast
moves get real motion blur (`motion_blur`: the shutter as a share of the
frame interval). The background follows the camera by `parallax`. Its blur
is baked into a small plate at the least blur the video uses; more is added
per frame, so blur can be keyed.

Footage is from Pexels (free licence); a spec can use any image or video as
`file:/abs/path`, or a flat `color:#RRGGBB`. The brief in
[docs/KEY_ART.md](../../docs/KEY_ART.md) applies: the phone screen is the only
paper, no music under the recitation, never a hexagram.

Specs written before the timeline (with `camera`, `captions`, `end_card`,
`duration`) are migrated when loaded: the framing is kept, the text is dropped.

## Your edits are never lost

Every change to a video's edit goes through `spec_store.py`:

- **Atomic.** Saved to a temp file, fsynced, renamed over the spec, then the directory is fsynced: a crash or power cut leaves the old version or the new one, never a half-written or empty file.
- **Stale saves are refused.** Each save carries the revision it was made from. If another tab or window saved the video since, the server refuses (409) and the editor offers **Keep mine** (the other version goes to the history) or **Load theirs** (your edits go to the history). Neither version is dropped.
- **Versions are kept outside the repo** (`~/.cache/bq-promo/spec-history/<video>/`): everything a save replaced, thinned over time (the last 40, hourly for 3 days, daily for 60), and a deleted video's last version, a restored-over one and a stale tab's edits are kept for a year. **History** in the top bar lists them with **Restore** (which keeps what it replaces) and brings back deleted videos. Deleting a video archives it.
- **Refused outright:** empty saves, non-object saves and an empty video over a real one. New / copy / rename are exclusive and atomic.
- **In the browser:** a failed save (the server restarting, a network blip) retries by itself (1, 2, 5, 10, then every 30 s) and the status says so; every unsaved edit is also held in this browser and recovered when the video reopens (or kept in the history if the video was saved elsewhere meanwhile); closing the tab with anything unsaved asks first.
- **On start**, the server checks every spec, puts back the last good version of a broken one and clears crash litter.
