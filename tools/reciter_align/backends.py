"""Acoustic models: audio -> per-frame CTC log-probabilities, and word -> token ids.

Every backend returns emissions with one extra final column (the "star" token,
log-prob 0) that stands for audio the text does not explain. Heavy imports
(torch, transformers) happen only when a backend is constructed.
"""

from __future__ import annotations

import subprocess
from contextlib import contextmanager
from functools import lru_cache

import numpy as np

from .text import consonants, letters

SAMPLE_RATE = 16_000


def decode_audio(path) -> np.ndarray:
    """Any audio file -> mono float32 at 16 kHz (needs ffmpeg)."""
    raw = subprocess.run(
        ["ffmpeg", "-nostdin", "-v", "error", "-i", str(path), "-map", "0:a:0",
         "-f", "f32le", "-ac", "1", "-ar", str(SAMPLE_RATE), "-"],
        capture_output=True, check=True,
    ).stdout
    return np.frombuffer(raw, dtype=np.float32).copy()


class Backend:
    name: str
    stride_s: float
    blank: int
    star: int
    word_delimiter: int | None = None
    # Weights wait in RAM and visit the GPU only while computing emissions, so the three
    # models never need to fit in VRAM together (a GPU shared with other work). Same models
    # and precision; Ghamdi 51 re-aligned this way moved one word boundary by one 20 ms frame.
    swap: bool = False
    # Where the route search's bars (route.RouteConfig) differ for this model.
    route: dict = {}
    spells = False  # hears letter by letter well enough to be checked against the text (spelling.py)

    def emissions(self, audio: np.ndarray) -> np.ndarray:
        raise NotImplementedError

    @contextmanager
    def _resident(self):
        if not self.swap:
            yield
            return
        self.model.to(self.device)
        try:
            yield
        finally:
            self.model.to("cpu")
            self._torch.cuda.empty_cache()

    def tokens(self, word: str) -> list[int]:
        raise NotImplementedError


def _device(torch):
    return "cuda" if torch.cuda.is_available() else "cpu"


class MmsAligner(Backend):
    """MMS-300m forced-aligner (1130 languages), Arabic romanised through uroman."""

    name = "MahmoudAshraf/mms-300m-1130-forced-aligner"

    def __init__(self, device: str | None = None, swap: bool = False):
        import torch
        from ctc_forced_aligner import load_alignment_model

        self._torch = torch
        self.device = device or _device(torch)
        self.swap = swap and self.device == "cuda"
        dtype = torch.float16 if self.device == "cuda" else torch.float32
        self.model, self.tokenizer = load_alignment_model("cpu" if self.swap else self.device, dtype=dtype)
        vocab = {k.lower(): v for k, v in self.tokenizer.get_vocab().items()}
        self.vocab = vocab
        self.blank = vocab["<blank>"]
        self.star = len(vocab)
        self.stride_s = self.model.config.inputs_to_logits_ratio / SAMPLE_RATE
        self._tokens = lru_cache(maxsize=None)(self._tokens_uncached)

    def emissions(self, audio: np.ndarray) -> np.ndarray:
        from ctc_forced_aligner import generate_emissions

        wave = self._torch.from_numpy(audio).to(self.model.dtype).to(self.device)
        with self._resident():
            # one window at a time when swapping: four 30 s windows need ~1.5 GB of activations
            emissions, _ = generate_emissions(self.model, wave, batch_size=1 if self.swap else 4)
            return emissions.float().cpu().numpy()

    def _tokens_uncached(self, text: str) -> tuple[int, ...]:
        from ctc_forced_aligner.text_utils import get_uroman_tokens

        romanised = get_uroman_tokens([text], "ara")[0].split()
        return tuple(self.vocab[t] for t in romanised if t in self.vocab)

    def tokens(self, word: str) -> list[int]:
        return list(self._tokens(letters(word)))


class _ChunkedHF(Backend):
    """A Hugging Face CTC model over character vocabularies, run in overlapping 20 s chunks."""

    name: str
    target_lang: str | None = None

    def __init__(self, device: str | None = None, window_s: float = 20.0, context_s: float = 2.0,
                 swap: bool = False):
        import torch
        from transformers import AutoModelForCTC, AutoProcessor

        self._torch = torch
        self.device = device or _device(torch)
        self.swap = swap and self.device == "cuda"
        kwargs = {"target_lang": self.target_lang} if self.target_lang else {}
        self.processor = AutoProcessor.from_pretrained(self.name, **kwargs)
        if self.target_lang:
            self.processor.tokenizer.set_target_lang(self.target_lang)
        model = AutoModelForCTC.from_pretrained(self.name, **kwargs).eval()
        if self.device == "cuda":
            model = model.half()  # cast before the move: the GPU never holds the fp32 copy
        self.model = model if self.swap else model.to(self.device)
        vocab = self.processor.tokenizer.get_vocab()
        self.vocab = vocab
        self.blank = vocab.get("<pad>", 0)
        self.word_delimiter = vocab.get("|")
        self.star = len(vocab)
        self.stride_s = self.model.config.inputs_to_logits_ratio / SAMPLE_RATE
        self.window_s, self.context_s = window_s, context_s

    def emissions(self, audio: np.ndarray) -> np.ndarray:
        torch = self._torch
        ratio = self.model.config.inputs_to_logits_ratio
        window = int(self.window_s * SAMPLE_RATE) // ratio * ratio
        context = int(self.context_s * SAMPLE_RATE) // ratio * ratio
        out = []
        with torch.inference_mode(), self._resident():
            for start in range(0, len(audio), window):
                lo, hi = max(0, start - context), min(len(audio), start + window + context)
                chunk = audio[lo:hi]
                chunk = (chunk - chunk.mean()) / np.sqrt(chunk.var() + 1e-7)  # what the processor does
                x = torch.from_numpy(chunk.astype(np.float32))[None].to(self.device).to(self.model.dtype)
                logits = self.model(x).logits[0].float()
                first = (start - lo) // ratio
                keep = min(window // ratio, logits.shape[0] - first)
                out.append(torch.log_softmax(logits[first:first + keep], dim=-1).cpu().numpy())
        emissions = np.concatenate(out)
        want = int(np.ceil(len(audio) / ratio))
        emissions = emissions[:want]
        return np.concatenate([emissions, np.zeros((len(emissions), 1), np.float32)], axis=1)

    def tokens(self, word: str) -> list[int]:
        return [self.vocab[c] for c in letters(word) if c in self.vocab]


class XlsrArabic(_ChunkedHF):
    """wav2vec2 XLSR-53 fine-tuned on Arabic characters: independent of MMS in data and vocabulary."""

    name = "jonatasgrosman/wav2vec2-large-xlsr-53-arabic"


class Mms1bArabic(_ChunkedHF):
    """MMS-1b-all with its Arabic adapter: a third opinion, trained on other data than either of the above."""

    name = "facebook/mms-1b-all"
    target_lang = "ara"


def one_per_hold(p: np.ndarray, hold_frames: np.ndarray, blank: int = 0) -> np.ndarray:
    """Phoneme probabilities (frames x phonemes) in which a sound held is one phoneme, not several.

    Where a phoneme comes again with nothing else heard since, at most `hold_frames` of it later,
    its probability goes to the blank. A vowel between two of a letter keeps them two. A little
    of it stays, for two words that meet in one held letter ("lahum ma"): the text has it twice.
    """
    p = p.copy()
    last, seen, again = blank, 0, False
    for t, heard in enumerate(p.argmax(axis=1)):
        if heard == blank:
            continue
        if heard != last:
            again = False
        elif t - seen > 1:  # it stopped and came back
            again = again or t - seen <= hold_frames[heard]
            if t - seen > hold_frames[heard]:
                again = False
        last, seen = heard, t
        if again:
            p[t, blank] += 0.95 * p[t, heard]
            p[t, heard] *= 0.05
    return p


class MuaalemSkeleton(Backend):
    """Quran Muaalem v3.2 (obadx): a phoneme CTC model trained on recitation itself.

    General speech models lose the letters of a Mujawwad, where one vowel can last seconds and
    a verse most of a minute: on 32 verses of Minshawi's they confirmed one repeat of dozens. This
    one spells such verses out, restarts included. It hears tajweed phonemes; the text here is
    compared by its consonants, hamza, and long u and i (see text.consonants), and the other vowels
    count as silence.
    """

    name = "obadx/muaalem-model-v3_2"
    # The weights as published under the MIT licence (2025-09-04 to 2026-12-11). Later revisions
    # carry the same file under the Quran Muaalem License, whose notice terms reach end users.
    revision = "01a1ef9fbe40d144ef845101e89ff924aed3fef5"
    HEAD = "level_to_lm_head.phonemes"
    SAME = {"\u06e5": "\u0648", "\u06e6": "\u064a", "\u06ba": "\u0646", "\u06fe": "\u0645"}  # long u, i; hidden n; n said as m
    # The model spells a long sound by saying its letter again (a ghunna is four m's, a madd up to
    # six u's). How long the next one may take to come and still be the same sound, held.
    HOLDS = {"\u06e5": 4.0, "\u06e6": 4.0, "\u0645": 1.5, "\u0646": 1.5, "\u06ba": 1.5, "\u06fe": 1.5}
    spells = True
    # It makes up no letters, so two are enough to look into ("qalu" said twice, quickly), and tells
    # neighbouring words apart. With 3 runs, and phrases ending only at the gap, Al-Shatri 2:8 and
    # 2:14 lost their repeats and Abdul Basit 2:14 was given 1-9 for 7-13. A wider window for 2:25,
    # 6-12 again: its end was out of sight, and 6-11 won.
    route = {"min_runs": 2, "inner_excess": 2, "word_end_margin_s": 0.1, "any_end": True,
             "context_after": 12, "max_phrase": 20, "near_best": 25.0, "min_support": 12.0}
    CONSONANTS = "ءبتثجحخدذرزسشصضطظعغفقكلمنهوي"

    def __init__(self, device: str | None = None, swap: bool = False):
        import json
        from pathlib import Path

        import torch
        from huggingface_hub import snapshot_download
        from safetensors.torch import load_file
        from transformers import Wav2Vec2BertConfig, Wav2Vec2BertModel

        self._torch, self.device = torch, device or _device(torch)
        self.swap = swap and self.device == "cuda"
        root = Path(snapshot_download(self.name, revision=self.revision,
                                      allow_patterns=["*.json", "model.safetensors"], ignore_patterns=["*/*"]))
        config = json.loads((root / "config.json").read_text())
        weights = load_file(root / "model.safetensors")
        drop = {"architectures", "model_type", "torch_dtype", "dtype", "transformers_version",
                "level_to_loss_weight", "level_to_vocab_size"}
        model = Wav2Vec2BertModel(Wav2Vec2BertConfig(**{k: v for k, v in config.items() if k not in drop}))
        model.load_state_dict({k.split(".", 1)[1]: v for k, v in weights.items() if k.startswith("wav2vec2_bert.")})
        self.model = model.eval()
        if self.device == "cuda":
            self.model = self.model.half()
        if not self.swap:
            self.model = self.model.to(self.device)
        self.head = weights[f"{self.HEAD}.weight"].float(), weights[f"{self.HEAD}.bias"].float()
        self.features = self._features(root)
        phonemes = json.loads((root / "vocab.json").read_text())
        phonemes = phonemes.get("phonemes", phonemes)
        self.vocab = {c: i for i, c in enumerate(self.CONSONANTS, 1)}
        self.blank, self.star, self.stride_s = 0, len(self.vocab) + 1, 0.04
        self._hold_frames = np.full(len(phonemes), 0.4 / self.stride_s)
        for letter, seconds in self.HOLDS.items():
            self._hold_frames[phonemes[letter]] = seconds / self.stride_s
        self._column = np.zeros(len(phonemes), int)  # phoneme -> consonant, or 0: silence
        for letter, i in phonemes.items():
            self._column[i] = self.vocab.get(self.SAME.get(letter, letter), 0)

    def _features(self, root):
        from transformers import AutoFeatureExtractor

        extract = AutoFeatureExtractor.from_pretrained(root)

        def features(chunk):
            x = extract(chunk, sampling_rate=SAMPLE_RATE, return_tensors="pt")
            return x["input_features"], x["attention_mask"]
        return features

    def emissions(self, audio: np.ndarray) -> np.ndarray:
        torch, hop = self._torch, round(self.stride_s * SAMPLE_RATE)
        window, context, out = 20 * SAMPLE_RATE, 3 * SAMPLE_RATE, []
        with torch.inference_mode(), self._resident():
            weight, bias = (t.to(self.device) for t in self.head)
            for start in range(0, len(audio), window):
                lo = max(0, start - context)
                chunk = audio[lo:start + window + context]
                if len(chunk) < SAMPLE_RATE // 10:
                    break
                x, mask = self.features(chunk)
                hidden = self.model(x.to(self.device, self.model.dtype),
                                    attention_mask=mask.to(self.device)).last_hidden_state[0]
                p = torch.softmax(hidden.float() @ weight.T + bias, dim=-1).cpu().numpy()
                first = (start - lo) // hop
                out.append(p[first:first + window // hop])
        p = one_per_hold(np.concatenate(out), self._hold_frames)
        merged = np.zeros((len(p), self.star), np.float32)
        for phoneme, column in enumerate(self._column):
            merged[:, column] += p[:, phoneme]
        merged = np.log(np.maximum(merged, 1e-12)).astype(np.float32)
        return np.concatenate([merged, np.zeros((len(merged), 1), np.float32)], axis=1)

    def tokens(self, word: str) -> list[int]:
        return [self.vocab[c] for c in consonants(word) if c in self.vocab]


class HafsSkeleton(MuaalemSkeleton):
    """quran-phoneme-w2v-bert v4.7 (uabbas79, MIT): the same phonemes from its own training, on
    learners' recordings as well as reciters'. On 72 clips of six slow voices it heard 27 of the
    28 restarts Muaalem did."""

    name = "uabbas79/quran-phoneme-w2v-bert"
    revision = "2389666937931bbedf3a5361ce8703575b93db06"
    HEAD = "lm_head"

    def _features(self, root):
        """Its own normalisation: a bin's variance is floored at the median bin's (its inference.py)."""
        from transformers import SeamlessM4TFeatureExtractor

        torch, extract = self._torch, SeamlessM4TFeatureExtractor(feature_size=80, num_mel_bins=80)

        def features(chunk):
            mel = torch.as_tensor(np.asarray(extract._extract_fbank_features(chunk)), dtype=torch.float32)
            variance = mel.var(0, keepdim=True)
            mel = (mel - mel.mean(0, keepdim=True)) / torch.sqrt(variance.clamp(min=float(variance.median())) + 1e-7)
            pairs = len(mel) // 2
            return mel[:2 * pairs].reshape(1, pairs, 160), torch.ones(1, pairs, dtype=torch.long)
        return features


BACKENDS = {"mms": MmsAligner, "xlsr": XlsrArabic, "mms1b": Mms1bArabic, "muaalem": MuaalemSkeleton,
            "hafs": HafsSkeleton}
