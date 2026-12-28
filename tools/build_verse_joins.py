#!/usr/bin/env python3
"""Which verse ends each reciter runs straight into the next verse, heard.

At a stop the last vowel is dropped and a tanwin is silent or an alif; joined,
the vowel is said and the tajweed of joined words runs across the verse end, as
where As-Sawaigh says 19:5's last word again: "waliyyay-yarithuni". The reader
carries its ink over such an end (VerseJoins.kt), so it must know them.

The text cannot say, nor can silence: recordings are cut close to the voice, and
most of As-Sudais's full stops have no pause after them. The two recitation
models spell it: the last 2.2 s of each verse and the first 1.4 s of the next
are put end to end and both write down the sounds, vowels included. An end is
joined when the closing word's last letter is heard with its vowel (a tanwin's
nun too, or what it became) and the next word's first letter straight after.

A verse is listed when one model hears that, the other does not hear a stop, and
the pause measured between the two is no longer than a held letter's closing.
Where they disagree it is left out: the ink then stops there, as it always has.
A last word that ends on a long vowel or a sukun is said alike either way, and is
never listed.

The verse's file rarely ends where its last word does: the letter the two verses
meet on is often held on this side of the cut (19:5's file closes on a whole
second of the next verse's ya). Each line also says when that sound begins and
when the clip ends, in ms of the verse's own clip, unless it falls in the next one.

    # JOINED: reciter_align's joined verse clips (`join`, or `slices join`)
    python3 tools/build_verse_joins.py hear --joined JOINED --out heard/20.json   # GPU, 90 s
    python3 tools/build_verse_joins.py table --heard heard                                     # -> assets/joins
"""

import argparse
import json
import re
import sqlite3
import sys
import wave
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_silence import DEFAULT_DB, ROOT, clips_stamp  # noqa: E402

ASSETS = ROOT / "app" / "src" / "main" / "assets" / "joins"
MODELS = ("muaalem", "hafs")
RATE = 16000
TAIL_S, HEAD_S = 2.2, 1.4
FRAME_S = 0.04
MAX_PAUSE_MS = 250

SHORT = "\u064e\u064f\u0650"
TANWIN = "\u064b\u064c\u064d\u0657\u065e\u0656"
SMALL_MEEM = "\u06e2\u06ed"
HELD_NUN = "ں۾"  # the models' hidden nun, and nun said as m
PAUSE_MARKS = re.compile("[\u06d6-\u06dc\u06de\u06e9\\s]")
UNHEARD = re.compile("[ڇۜـؙ۪]")  # qalqala and other shadings of a letter already written
SOUNDS_AS = {"\u0629": "ت", "أ": "ء", "إ": "ء", "ؤ": "ء", "ئ": "ء", "آ": "ء", "ٱ": "", "ا": "ء"}


def last_letter(word):
    """The letter the closing vowel or tanwin of [word] is said on; None when it ends on neither."""
    w = PAUSE_MARKS.sub("", word)
    w = re.sub(f"[{SMALL_MEEM}]$", "", w)
    w = re.sub("(?<=[\u064b\u0657\u06e2])[\u0627\u0649]$", "", w)
    w = re.sub(f"[{SMALL_MEEM}\u06e5\u06e6]$", "", w).replace("\u0654", "ء")
    m = re.search(f"([\u0621-\u064a])\u0651?([\u064b-\u0650{TANWIN}])\u0651?$", w)
    return SOUNDS_AS.get(m[1], m[1]) if m else None


def has_tanwin(word):
    w = re.sub(f"[{SMALL_MEEM}]$", "", PAUSE_MARKS.sub("", word))
    w = re.sub(f"[{SMALL_MEEM}]$", "", re.sub("[\u0627\u0649]$", "", w))
    return bool(w) and w[-1] in TANWIN


def first_letter(word):
    letter = next((c for c in PAUSE_MARKS.sub("", word) if "\u0621" <= c <= "\u064a" or c == "\u0671"), "")
    return SOUNDS_AS.get(letter, letter)


def heard(closing, opening, tail, head):
    """"join", "stop", "?" (too little heard) or "-" (said alike either way) between two verses' words.

    [tail] and [head] are one model's spelling of the sounds before and after the cut."""
    return junction(closing, opening, tail, head)[0]


def junction(closing, opening, tail, head):
    """[heard], and for a join how many of [tail]'s sounds come before the one the two verses meet on."""
    letter = last_letter(closing)
    if not letter:
        return "-", None
    kept = [i for i, c in enumerate(tail) if not UNHEARD.match(c)]
    tail, head = UNHEARD.sub("", tail), UNHEARD.sub("", head)
    if len(tail) < 2 or len(head) < 2:
        return "?", None
    # Before hamzat wasl the word meets what follows it: the article's lam, or a tanwin's nun.
    after = first_letter(opening) or ("ن" if has_tanwin(closing) else "[لنسشءا]")
    between = f"[|نں۾{first_letter(opening)}{'ۥۦ' if letter == 'ه' else ''}]"
    vowel = f"[{SHORT}]" + ("[ۥۦ]*" if letter == "ه" else "")
    spelled = f"{tail}|{head}"
    for m in re.finditer(rf"{letter}\|?{vowel}(?P<met>){between}*?{after}", spelled):
        if "|" in spelled[m.start():m.end() + 3]:
            return "join", kept[m.start("met")] if m.start("met") < len(tail) else None
    return "stop", None


def joined(closing, opening, pause_ms, spelled):
    """Whether the verse is listed: [spelled] holds each model's (tail, head)."""
    said = sorted(heard(closing, opening, *s) for s in spelled)
    return said in (["join", "join"], ["?", "join"]) and pause_ms <= MAX_PAUSE_MS


def met_ms(closing, opening, clip_ms, spelled, times):
    """When, in the verse's own clip of [clip_ms], the sound the two verses meet on begins; None once it is past
    the cut. [times] holds each model's ms of its tail's sounds, counted back from the cut."""
    met = []
    for (tail, head), at in zip(spelled, times):
        said, sound = junction(closing, opening, tail, head)
        if said == "join":
            met.append(0 if sound is None else at[sound])
    ms = round(sum(met) / len(met) / 10) * 10
    return None if ms >= 0 else max(0, clip_ms + ms)


def quiet_edges_ms(pcm):
    """The quiet a clip opens and closes on: 70 ms medians 20 dB under its loud parts, as EnglishPauses hears it."""
    hop = RATE // 100
    n = len(pcm) // hop
    if n < 8:
        return 0, 0
    power = (pcm[:n * hop].reshape(n, hop).astype(np.float64) ** 2).mean(1)
    db = 10 * np.log10(power + 1e-3)
    median = np.median(np.lib.stride_tricks.sliding_window_view(np.pad(db, 3, mode="edge"), 7), axis=1)
    loud = median >= np.sort(db)[int((n - 1) * 0.95)] - 20
    if not loud.any():
        return n * 10, n * 10
    return int(loud.argmax()) * 10, int(loud[::-1].argmax()) * 10


def junctions(joined_dir, surah):
    """(ayah, pause ms, clip ms, tail+head samples) at each verse end of [surah]."""
    clips = json.loads((joined_dir / f"{surah:03d}.clips.json").read_text())["clips"]
    origins = joined_dir / f"{surah:03d}.origins.json"  # where a range reciter's clips lie in his recording
    origins = dict(json.loads(origins.read_text())) if origins.exists() else None
    with wave.open(str(joined_dir / f"{surah:03d}.wav")) as w:
        audio = np.frombuffer(w.readframes(w.getnframes()), np.int16)
    tail_n, head_n = int(TAIL_S * RATE), int(HEAD_S * RATE)
    edges = {a: quiet_edges_ms(audio[at:at + n]) for a, at, n, _ in clips}
    for (a, at, n, _), (b, next_at, next_n, _) in zip(clips, clips[1:]):
        if b != a + 1:
            continue
        between = 0 if origins is None else max(0, origins[b] - origins[a] - n) * 1000 // RATE
        tail, head = audio[at:at + n][-tail_n:], audio[next_at:next_at + next_n][:head_n]
        window = np.concatenate([np.zeros(tail_n - len(tail), np.int16), tail, head,
                                 np.zeros(head_n - len(head), np.int16)])
        yield a, edges[a][1] + between + edges[b][0], n * 1000 // RATE, window.astype(np.float32) / 32768


class Speller:
    """Both models' spelling of a batch of junctions, cut where the verses meet, and when each sound before it began."""

    def __init__(self):
        import torch
        from huggingface_hub import snapshot_download
        from reciter_align.backends import BACKENDS
        from transformers import SeamlessM4TFeatureExtractor

        self.torch = torch
        self.models = {m: BACKENDS[m]() for m in MODELS}
        self.device = self.models[MODELS[0]].device
        self.letters = {}
        for key, model in self.models.items():
            root = Path(snapshot_download(model.name, revision=model.revision, allow_patterns=["*.json"],
                                          ignore_patterns=["*/*"]))
            vocab = json.loads((root / "vocab.json").read_text())
            self.letters[key] = {i: c for c, i in vocab.get("phonemes", vocab).items()}
        extract = SeamlessM4TFeatureExtractor(feature_size=80, num_mel_bins=80)
        self.window, self.filters = (torch.as_tensor(np.asarray(x), dtype=torch.float64, device=self.device)
                                     for x in (extract.window, extract.mel_filters))

    def features(self, audio):
        """backends' features for a whole batch at once: SeamlessM4T's filter bank, then each model's own scaling."""
        torch = self.torch
        x = torch.as_tensor(audio, dtype=torch.float64, device=self.device) * 2 ** 15
        frames = x.unfold(1, 400, 160)
        frames = frames - frames.mean(-1, keepdim=True)
        frames = torch.cat([frames[..., :1] * 0.03, frames[..., 1:] - 0.97 * frames[..., :-1]], -1) * self.window
        mel = torch.log((torch.fft.rfft(frames, 512).abs() ** 2 @ self.filters).clamp(min=1.192092955078125e-07)).float()
        variance, pairs = mel.var(1, keepdim=True), mel.shape[1] // 2
        floored = torch.maximum(variance, variance.median(-1, keepdim=True).values)
        mel = mel - mel.mean(1, keepdim=True)
        return {key: (mel / torch.sqrt(v + 1e-7))[:, :2 * pairs].reshape(len(mel), pairs, 160)
                for key, v in (("muaalem", variance), ("hafs", floored))}

    def __call__(self, windows):
        torch, out = self.torch, []
        features = self.features(np.stack(windows))
        for key, model in self.models.items():
            x = features[key].to(model.model.dtype)
            with torch.inference_mode():
                mask = torch.ones(x.shape[:2], dtype=torch.long, device=x.device)
                hidden = model.model(x, attention_mask=mask).last_hidden_state.float()
                weight, bias = (t.to(self.device) for t in model.head)
                best = (hidden @ weight.T + bias).argmax(-1).cpu().numpy()
            out.append([self._spell(row, self.letters[key]) for row in best])
        return list(zip(*out))

    @staticmethod
    def _spell(row, letters):
        sides, times, last, cut = ["", ""], [], -1, round(TAIL_S / FRAME_S)
        for i, p in enumerate(row):
            if p != last and p != 0:
                sides[int(i >= cut)] += letters[int(p)]
                if i < cut:
                    times += [round((i - cut) * FRAME_S * 1000)] * len(letters[int(p)])
            last = p
        return *sides, times


def hear(args):
    speller, rows, held = Speller(), [], []

    def flush():
        for (surah, ayah, pause, clip, _), spelled in zip(held, speller([h[-1] for h in held])):
            rows.append([surah, ayah, pause, clip, *spelled])
        held.clear()

    only = args.listed and set(listed_verses(args.listed))
    for surah in args.surah or range(1, 115):
        if only and not any(s == surah for s, _ in only):
            continue
        for ayah, pause, clip, window in junctions(args.joined, surah):
            if only and (surah, ayah) not in only:
                continue
            held.append((surah, ayah, pause, clip, window))
            if len(held) == 64:
                flush()
    if held:
        flush()
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(rows, ensure_ascii=False, separators=(",", ":")))
    print(f"{args.out}: {len(rows)} verse ends")


def listed_verses(path):
    """{(surah, ayah): (met, end) or ()} of a committed table."""
    rows = (tuple(map(int, line.split())) for line in path.read_text().splitlines() if not line.startswith("#"))
    return {row[:2]: row[2:] for row in rows}


def verse_edges(con):
    """(first word, last word) of every verse."""
    edges = {}
    for surah, ayah, word in con.execute("select surah_id, ayah_number, arabic from words order by 1, 2, position"):
        edges[surah, ayah] = (edges.get((surah, ayah), (word,))[0], word)
    return edges


def table(args):
    con = sqlite3.connect(f"file:{args.db}?mode=ro", uri=True)
    names = dict(con.execute("select id, name from reciters"))
    edges, verses = verse_edges(con), [tuple(r) for r in con.execute("select surah_id, ayah_number from words group by 1, 2")]
    args.out.mkdir(parents=True, exist_ok=True)
    for path in sorted(args.heard.glob("*.json"), key=lambda p: int(p.stem)):
        rows = json.loads(path.read_text())
        listed = []
        for s, a, pause, clip, *heard_by in rows:
            words, spelled = (edges[s, a][1], edges[s, a + 1][0]), [h[:2] for h in heard_by]
            if joined(*words, pause, spelled):
                ms = met_ms(*words, clip, spelled, [h[2] for h in heard_by])
                listed.append(f"{s} {a}" if ms is None else f"{s} {a} {ms} {clip}")
        lines = [f"# {names[int(path.stem)]}. Verses run into the next, heard by tools/build_verse_joins.py. surah ayah [met end, ms]"]
        stamp = clips_stamp(con, int(path.stem), verses)
        if stamp:
            lines.append(f"# clips: {stamp}")
        (args.out / f"{path.stem}.txt").write_text("\n".join(lines + listed) + "\n")
        print(f"{path.stem:>3} {names[int(path.stem)]}: {len(listed)} of {len(rows)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(required=True)
    h = commands.add_parser("hear")
    h.add_argument("--joined", type=Path, required=True)
    h.add_argument("--surah", type=int, action="append")
    h.add_argument("--listed", type=Path, help="hear again only the verse ends this table lists")
    h.add_argument("--out", type=Path, required=True)
    h.set_defaults(run=hear)
    t = commands.add_parser("table")
    t.add_argument("--heard", type=Path, required=True)
    t.add_argument("--db", type=Path, default=DEFAULT_DB)
    t.add_argument("--out", type=Path, default=ASSETS)
    t.set_defaults(run=table)
    args = parser.parse_args()
    args.run(args)


if __name__ == "__main__":
    main()
