#!/usr/bin/env python3
"""Index a range-sourced reciter's whole-surah recordings as per-verse byte ranges.

The reciters in tools/range_reciters.py have no per-verse files the app could
play with their word timings. Rather than host re-cut clips, each verse is a
*byte range of the one public surah MP3* on its CDN: the player asks for
`Range: bytes=a-b` and receives a few hundred whole MP3 frames that decode
exactly as the original did. This tool computes those ranges from our own word
alignment of the same recordings (tools/reciter_align, committed as
timing_sources/<key>-alignment.json.gz), whose times rebase onto a slice's own
clock with one subtraction.

For every verse it:

  1. scans the surah MP3 frame by frame (MPEG-1 Layer III, 44.1 kHz stereo, no
     CRC; anything else aborts) so a cut can only fall on a frame boundary. A
     variable-bitrate file's leading Xing/Info frame carries no audio: ffmpeg and
     the players drop it, so it is not a frame of the index's clock either;
  2. places the cut where the audio is quiet: inside the silence between two
     verses, or at the quietest instant within +-40 ms when verses touch;
  3. backs the start up by one warm-up frame, decoded but never heard, so the
     verse's first frame decodes exactly as in the whole recording, and by the
     frames that hold the bit reservoir that warm-up frame draws on
     (`main_data_begin`). Reservoir frames' bytes must be present but their
     sound must not be: the app zeroes their granule data (`silence_lead`,
     mirrored in Kotlin and TypeScript);
  4. records start/end byte, where the heard verse begins in source samples
     (`originSamples`, the clock of its word times), its heard length, the
     reservoir-only leading bytes, and `trimSamples`: how many decoded samples
     come before the verse. The app drops exactly those (gapless trim), so
     verses played back to back continue the recording sample for sample.
     Written to tools/timing_sources/<key>-verse-index.json.

The source MP3 hashes and byte sizes are pinned. The app refuses a source
whose size differs, because a re-encoded upstream file would silently shift
every range.

    tools/build_verse_index.py --reciter KEY --source DIR_OF_NNN.mp3 [--alignment FILE]
"""

import argparse
import hashlib
import json
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from range_reciters import BY_KEY  # noqa: E402
from reciter_align import artifact as alignment_artifact  # noqa: E402
from reciter_align.text import DEFAULT_DB, surah_words  # noqa: E402

RATE = 44_100
SAMPLES_PER_FRAME = 1_152
ONSETS_DIR = Path(__file__).resolve().parent / "audio_onsets"

# Cut policy, all in ms.
TOUCH_MS = 40          # a gap this small is "touching": the two verses share one cut
SNAP_MS = 40           # search +-SNAP_MS around a shared boundary for the quietest frame
HOP_MS = 2             # energy resolution of that search
SEAM_BACK_MS = 250     # verses said in one breath: how far before the next word their seam may lie
LEAD_CAP_MS = 150      # at most this much silence before a verse
MODEL_FRAME_MS = 40    # the aligner's time step
TAIL_CAP_MS = 250      # at most this much room after a verse (lets a madd decay)

# MPEG-1 Layer III bitrates (kbps) by header index; each frame names its own.
BITRATES_K = (0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)


def ms_to_samples(ms):
    return int(round(ms * RATE / 1000))


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def id3_size(data):
    if data[:3] != b"ID3":
        return 0
    size = 0
    for byte in data[6:10]:
        size = (size << 7) | (byte & 0x7F)
    return 10 + size + (10 if data[5] & 0x10 else 0)


def is_vbr_header(data, pos):
    """Whether the frame at `pos` is a Xing/Info/VBRI tag frame (stereo MPEG-1: tag after 32 side-info bytes)."""
    return data[pos + 36:pos + 40] in (b"Xing", b"Info", b"VBRI")


def is_vbr(data, pos):
    """Whether the tag frame at `pos` says variable bitrate: Xing or VBRI. "Info" is the same tag
    written by LAME/Lavc for a constant-bitrate file (Ajmi 47)."""
    return data[pos + 36:pos + 40] in (b"Xing", b"VBRI")


def scan_frames(path):
    """Return (frame_offsets, main_data_begin, payload_bytes) for an MP3.

    Only MPEG-1 Layer III at 44.1 kHz stereo without CRC is accepted, and every
    frame must follow the previous one exactly, so the walk lands on every header.
    """
    data = Path(path).read_bytes()
    pos = id3_size(data)
    if pos + 40 <= len(data) and is_vbr_header(data, pos):
        h = int.from_bytes(data[pos:pos + 4], "big")
        pos += 144 * BITRATES_K[(h >> 12) & 15] * 1000 // RATE + ((h >> 9) & 1)
    offsets, begin, payload = [], [], []
    while pos + 4 <= len(data):
        h = int.from_bytes(data[pos:pos + 4], "big")
        sync, version, layer = h >> 21, (h >> 19) & 3, (h >> 17) & 3
        bitrate_idx, rate_idx, padding = (h >> 12) & 15, (h >> 10) & 3, (h >> 9) & 1
        channels_mono = ((h >> 6) & 3) == 3
        if sync == 0x7FF and (((h >> 16) & 1) == 0 or channels_mono):
            raise SystemExit(f"{path}: frame at byte {pos} has a CRC or is mono; silence_lead needs neither")
        if sync != 0x7FF or version != 3 or layer != 1 or rate_idx != 0 or not bitrate_idx or bitrate_idx == 15:
            if data[pos:pos + 3] == b"TAG" and len(data) - pos == 128:
                break  # ID3v1 footer
            if not any(data[pos:]):
                break  # trailing zeros
            raise SystemExit(f"{path}: unexpected frame at byte {pos}: {h:08x}")
        length = 144 * BITRATES_K[bitrate_idx] * 1000 // RATE + padding
        if pos + length > len(data):
            break  # a truncated final frame is never part of a verse
        has_crc = ((h >> 16) & 1) == 0
        side_at = pos + 4 + (2 if has_crc else 0)
        side_len = 17 if channels_mono else 32
        offsets.append(pos)
        begin.append(((data[side_at] << 1) | (data[side_at + 1] >> 7)) & 0x1FF)
        payload.append(length - 4 - (2 if has_crc else 0) - side_len)
        pos += length
    offsets.append(pos)  # end sentinel
    return offsets, begin, payload


def start_skip(path):
    """Samples ffmpeg drops before the recording's first heard one: the encoder and decoder
    delay of a gapless tag in the leading Info frame (Ajmi 47, tagged Lavc: 576 + 529), else 0.

    The word times are measured on ffmpeg's decode, so this is where their clock starts on the
    frame clock: ffmpeg sample n is sample n + skip of the frames' own decode.
    """
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=start_time",
         "-of", "csv=p=0", str(path)],
        check=True, capture_output=True, text=True,
    ).stdout.strip()
    return round(float(out) * RATE) if out not in ("", "N/A") else 0


def decode(path):
    """Whole surah -> mono int16 at 44.1 kHz, on ffmpeg's clock (see start_skip)."""
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-map", "0:a:0", "-f", "s16le",
         "-ac", "1", "-ar", str(RATE), "-"],
        check=True, capture_output=True,
    ).stdout
    return np.frombuffer(raw, dtype=np.int16)


def units_of(surah, record):
    """Every audible unit of one surah as (onset_ms, offset_ms, kind, key), by time.

    Edges are the measured start and end of the sound (reciter_align.acoustics),
    not the aligner's token frames, so a cut never lands inside a word's tail.
    """
    words = record["words"]
    units = [
        (run["onsetMs"], run["offsetMs"], "verse", f"{surah}:{run['ayah']}",
         words[run["first"]][2], words[run["last"]][3])  # first word's start, last word's end (aligned)
        for run in record["runs"]
    ]
    for opening in record["openings"]:
        units.append((opening["onsetMs"], opening["offsetMs"], opening["kind"], opening["kind"],
                      opening["startMs"], opening["endMs"]))
    units.sort()
    return units


def lead_frames(begin, payload, wanted):
    """Frames before `wanted` whose bytes feed its bit reservoir (main_data_begin)."""
    need, count = begin[wanted], 0
    while need > 0 and wanted - count - 1 >= 0:
        count += 1
        need -= payload[wanted - count]
    return count


# Frames decoded only to warm the decoder before a verse's first heard frame.
WARM_FRAMES = 1

SEAM_SEARCH = 3   # frames either side a shared cut may move to find the quietest start


def silence_lead(data, lead_bytes):
    """Zero the granule data of every frame in data[:lead_bytes], in place.

    The lead frames exist only so the bit reservoir the first real frame reads
    from is present. Their own audio would replay the previous verse's tail, so
    each granule's part2_3_length and big_values (the first 21 of its 59 side-info
    bits) are cleared; the decoder then emits silence for them while still
    keeping their bytes in the reservoir. Needs MPEG-1 stereo frames, no CRC.
    """
    pos = 0
    while pos < lead_bytes:
        header = int.from_bytes(data[pos:pos + 4], "big")
        if header >> 21 != 0x7FF or ((header >> 16) & 1) == 0 or ((header >> 6) & 3) == 3:
            raise ValueError(f"cannot silence frame at {pos}: {header:08x}")
        for i in range(4):
            bit = 20 + i * 59
            for k in range(21):
                byte, shift = pos + 4 + (bit + k) // 8, 7 - (bit + k) % 8
                data[byte] &= ~(1 << shift) & 0xFF
        length = 144 * BITRATES_K[(header >> 12) & 15] * 1000 // RATE + ((header >> 9) & 1)
        pos += length
    if pos != lead_bytes:
        raise ValueError(f"lead of {lead_bytes} bytes is not whole frames")
    return data


def quiet_seam_frame(pcm, nominal):
    """Frame at which two touching verses meet, chosen where it is quietest.

    The first frame of a slice decodes without its predecessor's overlap, so
    its opening milliseconds are slightly shaped; make that happen where there
    is least sound to shape.
    """
    best, best_score = nominal, None
    for w in range(max(2, nominal - SEAM_SEARCH), nominal + SEAM_SEARCH + 1):
        window = pcm[w * SAMPLES_PER_FRAME:(w + 2) * SAMPLES_PER_FRAME].astype(np.float64)
        if len(window) < 2 * SAMPLES_PER_FRAME:
            continue
        score = (round(float(np.sqrt(np.mean(window * window))), 1), abs(w - nominal))
        if best_score is None or score < best_score:
            best_score, best = score, w
    return best


def _frame_rms(pcm, first, count):
    window = pcm[first * SAMPLES_PER_FRAME:(first + count) * SAMPLES_PER_FRAME].astype(np.float64)
    return float(np.sqrt(np.mean(window * window))) if len(window) else 1e9


def _frames_ms(ms):
    return -(-ms_to_samples(ms) // SAMPLES_PER_FRAME)


def _seam_score(pcm, frame):
    """How loud the two frames that open a slice at `frame` are (they decode without overlap)."""
    return round(_frame_rms(pcm, frame, 2), 1)


MAX_BLOCK = 8  # passes one verse's slice may hold


def assign_passes(units):
    """{verseKey: (lo, hi, first_ms, last_ms)}: the stretch of passes each verse's slice holds.

    A slice is one contiguous stretch of the recording and slices follow verse order, but a
    reciter may go back over several verses (10, 11, then 10, 11 again), so the passes cannot
    all sit in their own verse's slice. The passes, in the order spoken, are split into one
    block per verse, in verse order, each holding at least one pass of its own verse; the split
    that leaves the most recitation time inside its own verse's slice wins (above: verse 10
    holds 10, 11, 10 and verse 11 its second reading; the first reading of 11 is heard inside
    verse 10, unhighlighted, and no sound plays twice). A block never spans a spoken opening.
    """
    passes = sorted((u for u in units if u[2] == "verse"), key=lambda u: u[0])
    openings = [u for u in units if u[2] != "verse"]
    ayah_of = [int(u[3].split(":")[1]) for u in passes]
    verses = sorted(set(ayah_of))
    m, n = len(passes), len(verses)
    best = {(0, 0): (0, None)}  # (verses assigned, passes used) -> (own time, previous state)
    for j in range(n):
        for i in range(m):
            if (j, i) not in best:
                continue
            for k in range(i + 1, min(m, i + MAX_BLOCK) + 1):
                if m - k < n - j - 1:
                    break
                block = range(i, k)
                if verses[j] not in (ayah_of[b] for b in block):
                    continue
                lo, hi = passes[i][0], passes[k - 1][1]
                if k - i > 1 and any(lo < o[0] < hi for o in openings):
                    break
                own = sum(passes[b][1] - passes[b][0] for b in block if ayah_of[b] == verses[j])
                score = best[(j, i)][0] + own
                if (j + 1, k) not in best or score > best[(j + 1, k)][0]:
                    best[(j + 1, k)] = (score, (j, i))
    if (n, m) not in best:
        raise SystemExit(f"no verse-order split of passes {[u[3] for u in passes]}")
    spans, state = {}, (n, m)
    while state != (0, 0):
        j, k = state
        _, (pj, i) = best[state]
        block = passes[i:k]
        spans[f"{block[0][3].split(':')[0]}:{verses[pj]}"] = (
            block[0][0], max(u[1] for u in block), block[0][4], max(u[5] for u in block))
        state = (pj, i)
    return spans


# Tanwin as the QPC text writes it (open forms U+0656/U+0657/U+065E and the standard three).
TANWIN = frozenset("\u064B\u064C\u064D\u0656\u0657\u065E")
TANWIN_TAIL_MS = 200


# Before these the tanwin's n is assimilated whole, without ghunna (kathiratin la -> kathiratil-la):
# no nasal is left to keep (Fares Abbad 56:32-33, where a tail cut into "la").
FULL_IDGHAM = frozenset("\u0644\u0631")  # lam, ra


def tanwin_endings(surah, db_path=DEFAULT_DB):
    """Keys of the verses whose last word ends in tanwin said as a nasal before the next verse."""
    first, last = {}, {}
    for w in surah_words(surah, db_path, merged=False):
        first.setdefault(w.ayah, w.text)
        last[w.ayah] = w.text
    return {f"{surah}:{ayah}" for ayah, text in last.items()
            if TANWIN & set(text) and first.get(ayah + 1, " ")[0] not in FULL_IDGHAM}


def plan_cuts(surah, pcm, units, frames, tanwin=frozenset()):
    """{verseKey: (wanted_frame, end_frame)}: where each verse's slice begins and ends.

    The invariant that matters: a verse ends no later than the next one begins, so playing
    verses back to back never replays source audio (slices that overlapped repeated the end of
    one verse at the start of the next). Where the pause between two verses is short they share
    one seam, cut where the recording is quietest; where it is long each keeps only a little
    room, never past its own sound.
    """
    F = SAMPLES_PER_FRAME
    spans = assign_passes(units)
    seq = sorted(
        [(lo, hi, "verse", key, first_ms, last_ms) for key, (lo, hi, first_ms, last_ms) in spans.items()]
        + [u for u in units if u[2] != "verse"]
    )

    def windows(i):
        """(start window, end window) in frames for the verse at seq[i]."""
        lo, hi = seq[i][0], seq[i][1]
        prev = seq[i - 1] if i else None
        nxt = seq[i + 1] if i + 1 < len(seq) else None
        s1 = max(2, ms_to_samples(lo - 40) // F - 2)               # shaped opening frames end before the sound
        s0 = max(s1 - _frames_ms(LEAD_CAP_MS), -(-ms_to_samples(prev[1]) // F) if prev else 2, 2)
        e0 = -(-ms_to_samples(hi) // F) + 1                         # one frame of decay past the detected end
        e1 = min(e0 + _frames_ms(TAIL_CAP_MS), ms_to_samples(nxt[0]) // F if nxt else frames, frames)
        return (min(s0, s1), s1), (e0, max(e0, e1))

    seam_cache = {}

    def shared_seam(i):
        """Seam between seq[i] and seq[i+1] (both verses)."""
        if i not in seam_cache:
            _, (e0, e1) = windows(i)
            (s0, s1), _ = windows(i + 1)
            lo_f, hi_f = max(e0, s0), min(e1, s1)
            if lo_f <= hi_f:
                best = min(range(lo_f, hi_f + 1),
                           key=lambda f: (_seam_score(pcm, f), abs(f - (lo_f + hi_f) / 2)))
            else:
                # Their sounds run together, so neither verse's detected edge says where one ends and the
                # other begins. The aligned words do: the cut belongs after the last word's final sound and
                # before the next word's attack, at the quietest frame between them.
                # A verse ending in tanwin, read on into the next, ends on its nasal: the aligned word
                # stops at its last letter, and the quieter n after it is no seam (Ghamdi 82:13
                # na'imin wa-inna cut there heard "n-wa-inna"). The nasal never reaches past the next
                # word's attack, though: where that follows at once the n is carried onto it and the
                # aligned word already holds it (Tawfeek 4:62 tawfiqan ula'ika, 20 ms apart, would
                # have been cut 56 ms into "u").
                after_last = -(-ms_to_samples(seq[i][5] + 30) // F)
                before_next = ms_to_samples(seq[i + 1][4] - 30) // F
                # The aligned word ends at its last letter's first sound: a vowel or nasal held from there
                # into the next verse is still this verse's (Ghamdi 80:1 tawallaaa, 1.7 s of it; Tawfeek
                # 23:10 al-warithuuun), so the seam is looked for only just before the next word.
                after_last = max(after_last, before_next - _frames_ms(SEAM_BACK_MS))
                if seq[i][3] in tanwin:
                    after_last = max(after_last, min(-(-ms_to_samples(seq[i][5] + TANWIN_TAIL_MS) // F),
                                                     before_next))
                if before_next < after_last:
                    after_last = before_next = (after_last + before_next) // 2
                best = min(range(after_last, before_next + 1),
                           key=lambda f: (_seam_score(pcm, f), abs(f - (after_last + before_next) / 2)))
            seam_cache[i] = (best, lo_f <= hi_f)
        return seam_cache[i]

    cuts = {}
    for i, (lo, hi, kind, key, _first_ms, _last_ms) in enumerate(seq):
        if kind != "verse":
            continue
        (s0, s1), (e0, e1) = windows(i)
        prev = seq[i - 1] if i else None
        nxt = seq[i + 1] if i + 1 < len(seq) else None
        if prev and prev[2] == "verse" and shared_seam(i - 1)[1]:
            wanted = shared_seam(i - 1)[0]
        elif prev and prev[2] == "verse":
            wanted = shared_seam(i - 1)[0] if windows(i - 1)[1][0] > s1 else min(
                range(s0, s1 + 1), key=lambda f: (_seam_score(pcm, f), abs(f - s1)))
        else:
            wanted = min(range(s0, s1 + 1), key=lambda f: (_seam_score(pcm, f), abs(f - s1)))
        if nxt and nxt[2] == "verse" and shared_seam(i)[1]:
            end = shared_seam(i)[0]
        elif nxt and nxt[2] == "verse" and windows(i + 1)[0][1] < e0:
            end = shared_seam(i)[0]
        else:
            end = min(range(e0, e1 + 1), key=lambda f: (round(_frame_rms(pcm, f - 1, 1), 1), f))
        cuts[key] = (wanted, min(frames, end))
    return cuts


def opens_exactly(data, offsets, pcm, first, warm, wanted):
    """Whether a slice cut at `wanted` decodes from its first heard sample as the whole recording does.

    One warm-up frame is nearly always enough. Ajmi 12:1 is not: its warm-up frame reads back almost to
    the start of the reservoir frame before it and comes out wrong (8 ms, -38 dB)."""
    head = bytearray(data[offsets[first]:offsets[min(wanted + 2, len(offsets) - 1)]])
    silence_lead(head, offsets[warm] - offsets[first])
    raw = subprocess.run(["ffmpeg", "-v", "quiet", "-f", "mp3", "-i", "-", "-f", "s16le", "-ac", "1", "-ar", str(RATE), "-"],
                         input=bytes(head), check=True, capture_output=True).stdout
    heard = np.frombuffer(raw, dtype=np.int16)[(wanted - first) * SAMPLES_PER_FRAME:][:SAMPLES_PER_FRAME]
    at = wanted * SAMPLES_PER_FRAME
    return len(heard) > 0 and np.array_equal(heard, pcm[at:at + len(heard)])


def index_surah(surah, source_dir, record):
    path = source_dir / f"{surah:03d}.mp3"
    offsets, begin, payload = scan_frames(path)
    frames = len(offsets) - 1
    skip = start_skip(path)
    # On the frame clock (sample n in frame n // 1152): what ffmpeg dropped comes back as silence.
    pcm = np.concatenate([np.zeros(skip, dtype=np.int16), decode(path)])
    if abs(len(pcm) - frames * SAMPLES_PER_FRAME) > 2 * SAMPLES_PER_FRAME:
        raise SystemExit(f"{path}: decoded {len(pcm)} samples vs {frames} frames")
    shift = skip * 1000 / RATE
    units = [(u[0] + shift, u[1] + shift, u[2], u[3], u[4] + shift, u[5] + shift)
             for u in units_of(surah, record)]
    data = path.read_bytes()
    rates = [(int.from_bytes(data[o:o + 4], "big") >> 12) & 15 for o in offsets[:-1]]

    def first_of(wanted):
        # One whole frame before the verse is decoded for real (never heard), so the
        # decoder reaches the verse's first frame in the state continuous playback
        # would: its first granule overlaps the true previous one, sample-exact.
        warm = max(0, wanted - WARM_FRAMES)
        return warm, max(0, warm - lead_frames(begin, payload, warm))

    def frame_of(ms):
        return ms_to_samples(ms) // SAMPLES_PER_FRAME

    out = {}
    spans = assign_passes(units)
    cuts = plan_cuts(surah, pcm, units, frames, tanwin_endings(surah))
    for key, (wanted, last) in cuts.items():
        wanted = min(wanted, frames - 1)
        warm, first = first_of(wanted)
        if len(set(rates[first:last])) > 1:
            # A VBR source dropping to a low bitrate for a near-silent frame or two (Fares Abbad
            # 2:158: two 32 kbps frames in 128). Android seeks inside a slice by its first frame's
            # bitrate, so the slice must not hold both: start after them, or end before them,
            # never past the verse's own words.
            # The words this slice holds: its block of passes (assign_passes), which may hold a
            # neighbour's reading ahead of its own and leave one of its own to a neighbour.
            _lo, _hi, block_first, block_last = spans[key]
            # An aligned edge is good to one frame of the models (MODEL_FRAME_MS), and frames this small
            # hold next to no sound, so that much of them may lie inside it.
            words_from = -(-ms_to_samples(block_first + MODEL_FRAME_MS) // SAMPLES_PER_FRAME)
            words_to = frame_of(block_last - MODEL_FRAME_MS)
            start = next((w for w in range(wanted, words_from + 1)
                          if len(set(rates[first_of(w)[1]:last])) == 1), None)
            if start is not None:
                wanted = start
                warm, first = first_of(wanted)
            else:
                end = next((e for e in range(last, words_to - 1, -1) if len(set(rates[first:e])) == 1), None)
                if end is None:
                    raise SystemExit(f"{path}: {key} cannot be cut without mixing bitrates "
                                     f"{sorted({BITRATES_K[r] for r in rates[first:last]})}")
                last = end
        if not opens_exactly(data, offsets, pcm, first, warm, wanted):
            taken = max((end for _, end in cuts.values() if end <= wanted), default=0)
            wanted = next((w for w in (wanted - 1, wanted - 2)
                           if w >= taken and opens_exactly(data, offsets, pcm, first_of(w)[1], first_of(w)[0], w)), None)
            if wanted is None:
                raise SystemExit(f"{path}: {key} has no cut that decodes as the recording does")
            warm, first = first_of(wanted)
        if wanted * SAMPLES_PER_FRAME < skip:
            raise SystemExit(f"{path}: {key} would begin {skip - wanted * SAMPLES_PER_FRAME} samples before "
                             "the recording (its gapless skip)")
        out[key] = {
            "startByte": offsets[first],
            "endByte": offsets[last],
            "originSamples": wanted * SAMPLES_PER_FRAME - skip,  # on the word times' clock
            "durationSamples": (last - wanted) * SAMPLES_PER_FRAME,
            "leadBytes": offsets[warm] - offsets[first],
            "trimSamples": (wanted - first) * SAMPLES_PER_FRAME,
        }
    return surah, {"sourceBytes": offsets[-1], "clips": out}


def bitrate_summary(source_dir, surahs):
    """How the source files are encoded, for the index's `format` note."""
    counts = {}
    for s in surahs:
        data = (source_dir / f"{s:03d}.mp3").read_bytes()
        pos = id3_size(data)
        kbps = BITRATES_K[(int.from_bytes(data[pos:pos + 4], "big") >> 12) & 15]
        if is_vbr_header(data, pos):  # the tag frame's own header is no guide to the bitrate
            pos += 144 * kbps * 1000 // RATE + ((int.from_bytes(data[pos:pos + 4], "big") >> 9) & 1)
            kbps = BITRATES_K[(int.from_bytes(data[pos:pos + 4], "big") >> 12) & 15]
        label = "VBR" if is_vbr(data, id3_size(data)) else f"{kbps} kbps CBR"
        counts[label] = counts.get(label, 0) + 1
    return ", ".join(f"{n} at {label}" for label, n in sorted(counts.items(), key=lambda kv: -kv[1]))


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--reciter", required=True, choices=sorted(BY_KEY), help="tools/range_reciters.py key")
    parser.add_argument("--source", type=Path, required=True, help="dir of NNN.mp3 surah files")
    parser.add_argument("--alignment", type=Path,
                        help="reciter_align artifact for these recordings (default: the committed one)")
    parser.add_argument("--surahs", default="1-114", help="e.g. 1-114 or 1,2,112")
    parser.add_argument("--jobs", type=int, default=4)
    parser.add_argument("--write", action="store_true", help="write the committed index (needs all 114)")
    parser.add_argument("--out", type=Path, help="write the index here instead")
    args = parser.parse_args()
    reciter = BY_KEY[args.reciter]
    args.alignment = args.alignment or reciter.alignment

    aligned = alignment_artifact.load(args.alignment)
    if aligned["reciter"] != reciter.slug:
        sys.exit(f"{args.alignment} aligns {aligned['reciter']}, not {reciter.slug}")
    surahs = []
    for part in args.surahs.split(","):
        lo, _, hi = part.partition("-")
        surahs.extend(range(int(lo), int(hi or lo) + 1))

    sources = {}
    for s in surahs:
        path = args.source / f"{s:03d}.mp3"
        if not path.is_file() or path.stat().st_size == 0:
            sys.exit(f"missing source {path}")
        sources[s] = {"sha256": sha256_file(path), "bytes": path.stat().st_size}
        pinned = aligned["sources"][str(s)]
        if (sources[s]["sha256"], sources[s]["bytes"]) != (pinned["sha256"], pinned["bytes"]):
            sys.exit(f"{path} is not the recording the alignment was made from")

    clips = {}
    with ThreadPoolExecutor(args.jobs) as pool:
        futures = [pool.submit(index_surah, s, args.source, aligned["surahs"][str(s)]) for s in surahs]
        for future in futures:
            surah, result = future.result()
            sources[surah]["audioBytes"] = result["sourceBytes"]
            for key, clip in result["clips"].items():
                clips[key] = {**clip, "surah": surah}
            print(f"  surah {surah}: {len(result['clips'])} verses", flush=True)

    index = {
        "schema": 3,
        "reciterSlug": reciter.slug,
        "sampleRateHz": RATE,
        "samplesPerFrame": SAMPLES_PER_FRAME,
        "format": "MPEG-1 Layer III 44.1 kHz stereo (" + bitrate_summary(args.source, surahs)
                  + "); byte ranges start on a frame header",
        "alignment": {"file": reciter.alignment.name, "sha256": sha256_file(args.alignment)},
        "sourceUrlTemplate": reciter.source_url,
        "sources": {str(s): sources[s] for s in sorted(sources)},
        "clips": {k: clips[k] for k in sorted(clips, key=lambda k: tuple(map(int, k.split(":"))))},
    }
    target = reciter.index if args.write else args.out
    if args.write:
        durations = {
            k: c["durationSamples"] * 1000 // RATE for k, c in index["clips"].items()
        }
        (ONSETS_DIR / f"{reciter.slug}.json").write_text(json.dumps({
            "schema": 2,
            "reciterId": reciter.reciter_id,
            "reciterSlug": reciter.slug,
            "detector": {"source": "tools/build_verse_index.py", "minimumOffsetMs": 250},
            "scannedAyahs": len(durations),
            "offsets": {},
            "durations": durations,
        }, separators=(",", ":")) + "\n")
    if args.write and len(clips) != 6236:
        sys.exit(f"refusing to write a partial index: {len(clips)}/6236 verses")
    if target:
        target.write_text(json.dumps(index, separators=(",", ":")) + "\n")
        print(f"wrote {target}")
    print(f"{len(clips)} verses, {sum(c['endByte'] - c['startByte'] for c in clips.values()) / 1e6:.0f} MB of ranges")


if __name__ == "__main__":
    main()
