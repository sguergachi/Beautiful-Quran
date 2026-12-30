# quiet — a verse's loudness, and its voice, read natively

Reads an MP3's loudness from its Huffman-coded spectrum: no IMDCT, no
synthesis filterbank, spectrum capped at the speech band (4 kHz), of the
mid channel (L+R)/√2 — what a listener hears of both speakers. M/S frames
code it as channel 0; L/R frames (all of Hani's, 79% of Sudais's) decode
both channels' band and sum the lines. One dB value per
granule (13 ms at 44.1 kHz), timed as a gapless player hears it: the LAME
tag's encoder delay or an iTunSMPB comment (the app's verse clips) + 529
trimmed; a level is heard 0.8 granule into its granule.

Asked for the voice too (`qs_read`, `qs_hops`), it goes on from the same
spectrum in the same pass: the subbands under 4 kHz are put back together at
only the samples that are kept (every 4th at 44.1 kHz), and each ~20 ms hop's
loudness, pitch and change of colour are measured, the pitch as the likeliest path through the whole
recording (docs/TARJI.md, "Recording"), which no hop-by-hop reading can do. Each
hop also says how far the sound's colour is changing there, read from the first
2 ms of the same autocorrelations: the vowel, not the pitch. That is what the
words' light is made from (`docs/LIGHT_INK.md`).

One engine for the app, the web and the offline timing tools:

- `include/quiet.h` — the API: `qs_levels()`, `qs_read()`, `qs_hops()`. Portable C11,
  thread-safe.
- `src/quiet.c` — the engine, on `third_party/minimp3/minimp3_quiet.h`:
  minimp3 (CC0) with `minimp3_quiet.patch` applied, which stops Huffman
  decoding at the band and skips the rest by bit length.
- `src/hops.c` — loudness, pitch and colour of each hop. Every product of two samples
  is made once, eight lags at a time.
- `src/quiet_jni.c` — `com.beautifulquran.playback.QuietLevels`. The app
  builds it with AGP's CMake integration (NDK r30, CMake 4.4.5, 16 KB pages).
- `src/quiet_cli.c` — desktop: `quiet FILE.mp3 [BAND_HZ]` prints
  `seconds<TAB>dB` per granule. The desktop build also makes `libquiet.so`
  for Python ctypes.
- `wasm/` — the web's build: `node native/quiet/wasm/build.mjs` (clang, wasm-ld)
  writes `web/src/playback/quiet.wasm`, which is committed. `libc.c` is all the C
  library it needs. Run it after any change here; the web's tests check that you did.
- `prototype/` — the evaluation against ffmpeg-decoded PCM with the app's
  `EnglishPauses` rules (`evalq.py`, needs ffmpeg, numpy and the desktop
  build; `QUIET_LIB` overrides where it looks), and a CPU benchmark
  (`bench.c`, build line at its top).

Desktop build:

    cmake -S native/quiet -B build/quiet -G Ninja && cmake --build build/quiet

It is the app's only pause detector (`EnglishPauses`). Ink Lab → Sync shows
its CPU per audio minute, and "Measure battery" compares its current draw
on the phone with a full MediaCodec decode of the same verse.

The one silence the app must know before a verse's audio arrives, where a ۞
verse's voice starts (the player fixes its entry when the queue is built), is
read by the same engine offline: `tools/build_silence.py` writes each Murattal
reciter's `app/src/main/assets/silence/<id>.txt` (Hani's for every verse, as
the table it replaced) from the bytes the player gets, under the same rules
(`EnglishPausesParityTest` and `tools/test_build_silence.py` hold both copies
of them to one fixture). Against the hand-measured Hani table it replaced
(`prototype/hani-measured-quiet.txt`), it finds 114 of 115 verse openings,
the voice returning a median 5 ms before the table's; Hani 4:148, the click
the table was made for, 4281 ms against 4283.

Findings (2026-12-20, 7 reciters × 60 verses, ~/qasr/audio; same pause
rules throughout: −20 dB under the 95th percentile, ≥180 ms):

| Pauses vs | native | app's old full decode (ch0, block-mean) |
|---|---|---|
| ffmpeg mono mix, 8 kHz (what is heard), F1 | **0.942** | 0.810 |
| Hani's measured quiet (prototype/hani-measured-quiet.txt, 570 spans), recall | **0.951** | 0.886 |

Per reciter vs the mono mix (recall/precision): Minshawi .99/.98, Husary
.98/.99, Alafasy .99/.90, Hani .91/.87, Abdul Basit .98/.98, Shuraym
.91/.93, Sudais .87/.92. Edges ~10 ms. Where native and a decode disagree
the decoded level sits at −18 to −22 dB: borderline pauses, not misses.

What did not help: a low cut (80–250 Hz), narrower bands (1.5–2.5 kHz),
±1 dB on the threshold, a two-level (core/extend) rule and power smoothing
over 2–3 granules each trade recall for precision without gaining F1.
Reading only channel 0 was the one real loss: in L/R frames that is the
left speaker alone (Hani F1 0.78 → 0.89 when fixed).

CPU (x86, `prototype/bench.c`): 5.9 ms per audio-minute for M/S reciters
(10,000× realtime, 8× less than a full minimp3 decode); 10.7–11.8 for the
L/R ones, which decode two channels' band (5,000× realtime, 4–5× less).

With the voice as well: about 25–35 ms per audio-minute, where decoding the
verse with MediaCodec and measuring it in Kotlin took over a second. The samples
match ffmpeg's mono mix with no offset (correlation .98–1.0, 10 recordings), and
the levels are unchanged by asking for them. `tools/test_voice_hops.py` checks
`qs_hops` on voices of known pitch, and holds it to the fixtures the app's unit
tests judge (they cannot load the engine), and to the MP3 the web's build and the phone's
(`VoiceEngineTest`, on a device) are held to.

To regenerate the patched header after updating minimp3:

    patch -o third_party/minimp3/minimp3_quiet.h third_party/minimp3/minimp3.h minimp3_quiet.patch
