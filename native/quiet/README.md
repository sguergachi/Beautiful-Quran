# quiet — silence detection without decoding

Reads an MP3's loudness from its Huffman-coded spectrum: no stereo
processing, no IMDCT, no synthesis filterbank, first channel only (mid in
M/S frames), spectrum capped at the speech band (4 kHz). One dB value per
granule (13 ms at 44.1 kHz), timed as a gapless player hears it: the LAME
tag's encoder delay or an iTunSMPB comment (the app's verse clips) + 529
trimmed; a level is heard 0.8 granule into its granule.

One engine for the app and the offline timing tools:

- `include/quiet.h` — the API, `qs_levels()`. Portable C11, thread-safe.
- `src/quiet.c` — the engine, on `third_party/minimp3/minimp3_quiet.h`:
  minimp3 (CC0) with `minimp3_quiet.patch` applied, which stops Huffman
  decoding at the band and skips the rest by bit length.
- `src/quiet_jni.c` — `com.beautifulquran.playback.QuietLevels`. The app
  builds it with AGP's CMake integration (NDK r30, CMake 4.4.5, 16 KB pages).
- `src/quiet_cli.c` — desktop: `quiet FILE.mp3 [BAND_HZ]` prints
  `seconds<TAB>dB` per granule. The desktop build also makes `libquiet.so`
  for Python ctypes.
- `prototype/` — the evaluation against ffmpeg-decoded PCM with the app's
  `EnglishPauses` rules (`evalq.py`, needs ffmpeg, numpy and the desktop
  build; `QUIET_LIB` overrides where it looks), and a CPU benchmark
  (`bench.c`, build line at its top).

Desktop build:

    cmake -S native/quiet -B build/quiet -G Ninja && cmake --build build/quiet

In the app, Ink Lab → Sync → "Native silence" switches to a full MediaCodec
decode for comparison, shows the engine's CPU per audio minute, and
"Measure battery" compares both engines' current draw on the phone.

Findings (2026-12-20, 7 reciters, ~/qasr/audio):
- Loudness tracks decoded PCM at r = 0.93–0.999 (side info alone: 0.15–0.95).
- Pauses vs a full decode: recall 0.96–1.00 for Minshawi, Husary,
  Alafasy, Abdul Basit, Shuraym; Sudais 0.76–0.83, Hani 0.53–0.62 (their
  pauses sit within ~2 dB of the −20 dB cut; ours reads ~2 dB higher in
  pauses because the codec still codes room noise). Edges ~10 ms apart.
  The app keeps the full decode for those two (`EnglishPauses.readsNatively`).
- CPU: 6–9 ms per audio-minute on x86 (≈8,500× realtime), 4.5–8× less
  than a full minimp3 decode.

To regenerate the patched header after updating minimp3:

    patch -o third_party/minimp3/minimp3_quiet.h third_party/minimp3/minimp3.h minimp3_quiet.patch
