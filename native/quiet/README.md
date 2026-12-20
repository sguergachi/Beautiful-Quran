# quiet — silence detection without decoding (prototype)

Reads an MP3's loudness from its Huffman-coded spectrum: no stereo
processing, no IMDCT, no synthesis filterbank, first channel only (mid in
M/S frames), spectrum capped at the speech band (4 kHz). One dB value per
granule (13 ms at 44.1 kHz), timed as a gapless player hears it (LAME
encoder delay + 529 trimmed; centre ≈ granule start + 0.8 granule).

- `quiet.c` — `qs_levels()`; includes `minimp3_quiet.h`, which is
  `third_party/minimp3/minimp3.h` (CC0) with `minimp3_quiet.patch` applied
  (caps spectral pairs decoded).
- `prototype/` — desktop evaluation against ffmpeg-decoded PCM with the
  app's `EnglishPauses` rules, and a CPU benchmark.

Findings (2026-12-20, 7 reciters, ~/qasr/audio):
- Loudness tracks decoded PCM at r = 0.93–0.999 (side info alone: 0.15–0.95).
- Pauses vs today's detector: recall 0.96–1.00 for Minshawi, Husary,
  Alafasy, Abdul Basit, Shuraym; Sudais 0.76–0.83, Hani 0.53–0.55 (their
  pauses sit within ~2 dB of the −20 dB cut; ours reads ~2 dB higher in
  pauses because the codec still codes room noise). Edges ~10 ms apart.
- CPU: 6–9 ms per audio-minute on x86 (≈8,500× realtime), 4.5–8× less
  than a full minimp3 decode.

Build: `patch -o minimp3_quiet.h third_party/minimp3/minimp3.h minimp3_quiet.patch`
