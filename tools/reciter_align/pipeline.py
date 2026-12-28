"""One surah recording -> its alignment record."""

from __future__ import annotations

from functools import lru_cache
from dataclasses import replace

import re

import numpy as np

from . import crosscheck, spelling
from .reorder import WHOLE_VERSES, heard_by_one, reorder, said_again, whole_words, with_neighbours
from .acoustics import Energy
from .backends import decode_audio
from .route import RouteConfig, block_gain, inserted_blocks, resolve_route
from .text import DEFAULT_DB, starts_merged, surah_words
from .windowed import AlignConfig, align_route

WEAK_SCORE = -2.5  # a word matched this poorly is listed for review
BIG_DISAGREEMENT_S = 0.5  # models further apart than this go to a third model
SHORT_MS = 40      # a word squeezed into less than this is listed for review


def _ms(frames, stride_s):
    return int(round(frames * stride_s * 1000))


# How far round its verse a clip may go. Al-Ajmi reads on for up to eight short verses, then takes them
# all again (50:15 holds 15 to 22), and may begin a clip well before its verse (LEAD_WORDS of clips.py).
VERSES_BEFORE, VERSES_AFTER = 14, 10

HELD_S = 2.0  # the longest gap in one held letter: the letter again after this is said again

TANWIN = "\u064b\u064c\u064d\u0656\u0657\u065e\u08f0\u08f1\u08f2"
STOPS = "\u06d6\u06d7\u06da\u06db\u06dc"  # signs where a reciter may stop
MERGES = "\u064a\u0631\u0645\u0644\u0648\u0646"  # the letters a nun or tanwin merges into


def _first_sounds(emissions, backend, route, placements, check=None, energy=None):
    """Placements in which each word starts at its first sound, where the path took a later one.

    * A word written with hamzat wasl starts at its hamza where one is said. Joined to the word
      before it has none, and `consonants` leaves it out; after a stop it is the word's first sound
      (Minshawi 15:1 "Allahu": the lam came 0.8 s after it).
    * A letter held long enough, or merged from the word before ("man yasha'" is "may-yasha'"),
      is heard twice, and either hearing serves the path as well (Abdul
      Basit 2:43 "aqimu s-salah": the second sad, 0.5 s in). The first one is the word's start: no
      other word claims it, and nothing else is heard between.

    `check` is the second model and its emissions. An earlier hearing counts only if that model has
    the letter there too (Minshawi 2:70 "lana ma": the first misheard the nun as a mim)."""
    if not backend.spells:
        return placements
    hamza, ha = backend.vocab.get("\u0621"), backend.vocab.get("\u0647")
    into = {backend.vocab.get(c) for c in MERGES}
    held = round(HELD_S / backend.stride_s)
    best, out, before = emissions[:, :backend.star].argmax(axis=1), list(placements), None
    other = second = None
    if check and check[1].spells:
        second, other = check[1], check[0][:, :check[1].star].argmax(axis=1)

    def both_hear(t, letter):  # the second hears a letter up to 0.2 s sooner
        at = t * backend.stride_s
        return other is None or letter in other[max(0, round((at - 0.4) / second.stride_s)):
                                                round((at + 0.28) / second.stride_s)]

    nasals = {backend.vocab.get("\u0645"), backend.vocab.get("\u0646")}
    taa, noon = backend.vocab.get("\u062a"), backend.vocab.get("\u0646")

    def read_on(t, letter):  # no pause between the last hearing of the letter before t, and t
        back = next((k for k in range(t - 1, max(0, t - held), -1) if best[k] == letter), None)
        if energy is None or back is None:
            return False
        lo, hi = back * backend.stride_s, t * backend.stride_s
        return energy.quietest(lo, hi) > energy.level(max(0.0, lo - 2), hi) - JOINED_DB

    for i, p in enumerate(placements):
        if p is None:
            continue
        first = next(iter(backend.tokens(route[i].text)), None)
        if before is not None and first == taa and best[p.start] == taa and "\u0629" in route[before].text[-4:]:
            # "qiblatan tarda" (2:144): the first t closes the word before, whose ta marbuta is not in its text.
            t = p.start
            while t < p.end and best[t] in (taa, backend.blank):
                t += 1
            while t < p.end and best[t] in (noon, backend.blank):
                t += 1
            if noon in best[p.start:t] and t < len(best) and best[t] == taa and both_hear(t, taa):
                p = out[i] = replace(p, start=t, end=max(p.end, t + 1))

        def floor(letter):
            # A last letter written but not heard ("aqimu s-", its long u cut short) lies anywhere in
            # the silence, so the word before bounds the search by its end only where it has the
            # letter too: that hearing may be its own ("uli l-albab").
            if before is None:
                return 0
            said = list(backend.tokens(route[before].text))
            end = route[before].text[-5:]
            marbuta = "\u0629" in end
            merged = letter in into and any(c in end for c in TANWIN)
            stop = any(c in end for c in STOPS)
            if (stop and letter in said[-1:] and starts_merged(route[i].text) and not marbuta
                    and read_on(p.start, letter)):
                return placements[before].start + 1  # "anfusikum-mata'": the sign is there, the stop is not (Alafasy 10:23)
            if stop and ((letter in said[-1:] and not marbuta and not merged) or (letter == ha and marbuta)):
                # Read on, "sabili llah" has the held lam of the second word straight after the first.
                # At a stop the word before closes on this letter ("al-haqq. qad"; "al-jannah. hum", its ta
                # marbuta a ha at a stop), so an earlier hearing is its own. Not where a
                # tanwin follows the letter: "ghuduwwan wa" merges into the next word's.
                return p.start
            if letter not in said:
                return placements[before].start + 1
            if merged and letter == said[-1] and not marbuta and "\u0651" not in end:
                # "wahyuy-yuha" (53:4): of the hearings in a row, the first is wahy's own, the next opens yuha.
                runs, t = [], p.start
                while t > placements[before].start and best[t] in (letter, backend.blank):
                    if best[t] == letter and best[t - 1] != letter:
                        runs.append(t)
                    t -= 1
                if len(runs) > 1:
                    return runs[-2]
            if marbuta and taa not in said:  # "ayatay-yu'ridu" (54:2): the ya after the t is not aya's own
                for t in range(placements[before].start, placements[before].end):
                    if best[t] == taa and both_hear(t, taa):
                        return t + 1
            return placements[before].end

        closes = None if before is None or starts_merged(route[i].text) else next(
            iter(list(second.tokens(route[before].text))[-1:] if second else []), None)

        def misheard(t):  # "qablahum wa la" (Hani 55:56): the first took the m for a w, the second has the m there, then the w
            if closes is None or closes == first:
                return False
            at = t * backend.stride_s
            near = other[max(0, round((at - 0.18) / second.stride_s)):round((at + 0.32) / second.stride_s)].tolist()
            return closes in near and first in near and first not in near[:near.index(closes)]

        start = t = p.start
        # What opens the verse has no word before it to be mistaken for, and one hearing is enough.
        opens = before is None
        while t > floor(first) and best[t - 1] in (backend.blank, first) and start - t < held:
            t -= 1
            if best[t] == first and (opens or both_hear(t, first) and not misheard(t)):
                start = t
        if first in nasals and starts_merged(route[i].text) and before is not None:
            # A merged nasal, long and through the nose, is an m to one model and an n to the other.
            own, t = nasals - set(list(backend.tokens(route[before].text))[-1:]), start
            while t > floor(first) and best[t - 1] in {backend.blank, first, *own} and start - t < held:
                t -= 1
                if best[t] in own and (first == best[t] or both_hear(t, first)) and any(both_hear(t, k) for k in own):
                    start = t
        if opens and other is not None:
            # Not heard by the first model at all (As-Sudais 86:3 "an-najm", its n)
            its = next(iter(second.tokens(route[i].text)), None)
            ahead = round((start * backend.stride_s - 0.06) / second.stride_s)
            t = min(ahead, len(other) - 1)
            while t > 0 and other[t] in (second.blank, its) and ahead - t < HELD_S / second.stride_s:
                if other[t] == its and ahead - t > 0.3 / second.stride_s and not (best[round(t * second.stride_s / backend.stride_s):start] != backend.blank).any():
                    start = min(start, round((t * second.stride_s + 0.06) / backend.stride_s))
                t -= 1
        if hamza and route[i].text.lstrip("\u06de ").startswith("\u0671"):  # 24:35 opens on the hizb mark
            t = start - 1
            while t >= floor(hamza) and best[t] == backend.blank:
                t -= 1
            if t >= floor(hamza) and best[t] == hamza and (opens or both_hear(t, hamza)):
                while t > floor(hamza) and best[t - 1] == hamza:
                    t -= 1
                start = t
        if start == p.start and other is not None and before is not None and first not in best[max(0, start - 1):start + 3]:
            # The first model has no such letter here; the second may ("qurrata a'yun", its hamza, 25:74).
            its = next(iter(second.tokens(route[i].text)), None)
            lo = round((placements[before].start * backend.stride_s + 0.1) / second.stride_s)
            near = [t for t in range(max(1, lo), min(len(other), round(p.end * backend.stride_s / second.stride_s)))
                    if other[t] == its and other[t - 1] != its
                    and abs(t * second.stride_s + 0.06 - start * backend.stride_s) <= 0.5]
            if near:
                start = round((min(near, key=lambda t: abs(t * second.stride_s + 0.06 - start * backend.stride_s))
                               * second.stride_s + 0.06) / backend.stride_s)
        if before is not None and starts_merged(route[i].text):
            # Stopped on "lakum", then "minhu" (Husary 16:10, 7 s on): the first mim closed the word before.
            t = start
            while t < p.end and best[t] == first:
                t += 1
            quiet = t
            while t < len(best) and best[t] == backend.blank:
                t += 1
            if t - quiet > held and t < len(best) and best[t] == first and both_hear(t, first):
                out[i] = replace(p, start=t, end=max(p.end, t + 1))
                out[before] = replace(out[before], end=max(out[before].end, quiet))
                before = i
                continue
        if start != p.start:
            out[i] = replace(p, start=start, end=max(p.end, start + 1))
            if before is not None and out[before].end > start:
                out[before] = replace(out[before], end=start)
        before = i
    return out


def _closes_on(word, letter, backend):
    """Whether `word`, said with a stop after it, ends on `letter`, and the Mushaf lets a reciter stop there."""
    end = word[-5:]
    # Joined on, "subhanahu" closes on a long u; at a stop, on its h.
    last = backend.vocab.get("\u0647") if set("\u0629\u06e5\u06e6") & set(end) else next(
        iter(list(backend.tokens(word))[-1:]), None)
    return letter is not None and letter == last and any(c in end for c in STOPS)


def _stopped(energy, lo, hi, level, likely):
    """Whether the voice stops from `lo` to `hi`. A held m, l or w can hum 23 dB under the voice for more than a
    second (Minshawi's Mujawwad 2:209 "zalaltum-min"), and a room can ring as loud after a stop: only where a stop is
    `likely` is that quiet enough, elsewhere it takes a long silence."""
    return hi - lo >= STOP_S and (
        likely and energy.quietest(lo, hi, STOP_S) < level - STOP_DB
        or hi - lo >= LONG_STOP_S and energy.quietest(lo, hi, LONG_STOP_S / 2) < level - LONG_STOP_DB)


def _after_the_stop(emissions, backend, placements, route, energy, check=None):
    """Placements in which no word starts before a stop that comes ahead of its own first sound.

    A reciter who stops on the letter the next word opens with says it twice, either side of the breath:
    "al-jannah. hum" (2:82), "umama. minhum" (7:168). The path may take the first for both, and the
    word would light through the pause. Where the voice stops between two hearings of the letter, the word
    starts at the later. Where neither model has the letter again and the word's second one comes next
    ("subhanah. huwa", Minshawi's Mujawwad 39:4), it starts where the voice comes back."""
    if not backend.spells or energy is None:
        return placements
    stride, best = backend.stride_s, emissions[:, :backend.star].argmax(axis=1)
    models = [(best, backend, 0.0)]
    if check and check[1].spells:
        models.append((check[0][:, :check[1].star].argmax(axis=1), check[1], 0.06))
    # Between the two sounds of a doubled b, t, d... the voice is shut off, for as long as the reciter likes.
    said_long = {backend.vocab.get(c) for c in MERGES + "\u0647"}
    out, before = list(placements), None
    for i, p in enumerate(placements):
        if p is None or before is None:
            before = i if p is not None else before
            continue
        said, end = list(backend.tokens(route[i].text)), len(best)
        first = next(iter(said), None)
        t = p.start
        while t < end and best[t] == backend.blank and t - p.start < 3:
            t += 1
        if t < end and best[t] != first:
            t = p.start
            while t > 0 and best[t] == backend.blank and p.start - t < 3:
                t -= 1
        if first is not None and t < end and best[t] == first:
            while t < end and best[t] == first:
                t += 1
            after = t
            while t < end and best[t] == backend.blank:
                t += 1
            following = next((q.start for q in placements[i + 1:] if q is not None), end)
            if t < end and t <= following:  # what is said after the next word has begun is not this one's
                lo, hi = after * stride, t * stride  # silent from here to the next letter heard
                level = energy.level(max(0.0, lo - 3), min(end * stride, hi + 3))
                closes = _closes_on(route[before].text, first, backend)
                likely = closes and (first in said_long or hi - lo >= LONG_STOP_S)
                again = None
                for letters, model, lag in models:
                    its = next(iter(model.tokens(route[i].text)), None)
                    a, b = round((lo - lag + STOP_S) / model.stride_s), round((hi - lag) / model.stride_s) + 1
                    heard = next((k for k in range(max(1, a), min(len(letters), b))
                                  if letters[k] == its and letters[k - 1] != its), None)
                    if heard is not None and _stopped(energy, lo, heard * model.stride_s + lag, level, likely):
                        again = round((heard * model.stride_s + lag) / stride)
                        break
                if again is None and closes and said[1:2] == [best[t]] and _stopped(energy, lo, hi, level, False):
                    again = min(t - 1, max(after, round(energy.onset(hi, lo, level) / stride)))
                if again is not None and p.start < again < following:
                    out[i] = replace(p, start=again, end=max(p.end, again + 1))
                    out[before] = replace(out[before], end=max(out[before].end, after))
        before = i
    return out


def _held_starts(emissions, backend, check_emissions, check, route, placements, later):
    """Of the words the second model starts `later` (index -> seconds), those that only hold their
    first letter meanwhile: both models hear it at our start, and up to theirs nothing else."""
    best, other = emissions[:, :backend.star].argmax(axis=1), check_emissions[:, :check.star].argmax(axis=1)
    out = set()
    for i, d in later.items():
        first, its_first = (next(iter(b.tokens(route[i].text)), None) for b in (backend, check))
        if not 0 < d <= HELD_S or not first or not its_first:
            continue
        start, at = placements[i].start, placements[i].start * backend.stride_s
        near = range(max(0, round((at - 0.4) / check.stride_s)), round((at + 0.28) / check.stride_s))
        # The last one: "waylun yawma'idhin" has a ya of its own just before.
        hearing = next((t for t in reversed(near) if t < len(other) and other[t] == its_first), None)
        if hearing is None or best[start] != first:
            continue
        ours = {int(k) for k in best[start:start + round(d / backend.stride_s)]}
        theirs = {int(k) for k in other[hearing:round((at + d) / check.stride_s)]}
        if ours <= {first, backend.blank} and theirs <= {its_first, check.blank}:
            out.add(i)
    return out


def _heard_only_by_check(emissions, backend, check_emissions, check, route, placements, earlier):
    """Of the words the second model starts `earlier` (index -> seconds, negative), those whose first letter
    it hears there and holds, where the first model made out letters no word near has (As-Sudais 2:43)."""
    best, other = emissions[:, :backend.star].argmax(axis=1), check_emissions[:, :check.star].argmax(axis=1)
    out = []
    for i, d in earlier.items():
        its = next(iter(check.tokens(route[i].text)), None)
        ours = placements[i].start
        a, b = round((ours * backend.stride_s + d) / check.stride_s), round(ours * backend.stride_s / check.stride_s)
        if d >= 0 or not its or {int(k) for k in other[a:b]} - {check.blank} != {its}:
            continue
        near = {t for j in (i - 1, i) if j >= 0 for t in backend.tokens(route[j].text)}
        made_out = {int(k) for k in best[round(ours + d / backend.stride_s):ours]} - {backend.blank}
        if made_out and not made_out & near:
            out.append(i)
    return out


def _merged_from_the_check(backend, check_emissions, check, route, placements, earlier, energy):
    """Of the words the second model starts `earlier`, those written to open on a letter merged from the word before,
    which it hears held from there to our start, where the first model hears it only as it lets go
    ("qawmum-min", 49:11: Hani holds the m a second). The letter must come after the word before is through,
    and the voice must not stop: a closing m, then "min" after a breath, is no merger.

    Nothing marks a tanwin merged into a waw or ya. That counts only where the word before closes on the same
    letter ("lahwuw-wa zina", Hani 57:20), so that its own hearing and the merged one can be told apart."""
    other = check_emissions[:, :check.star].argmax(axis=1)
    out = []
    for i, d in earlier.items():
        if d > -0.3 or i == 0 or route[i].ayah != route[i - 1].ayah or placements[i - 1] is None:
            continue  # it hears every word some 0.05 s sooner; less than this is no held letter
        text, before = route[i].text, route[i - 1].text
        its = next(iter(check.tokens(text)), None)
        said = list(check.tokens(before))
        if not starts_merged(text) and not (its in {check.vocab.get("\u0648"), check.vocab.get("\u064a")}
                                            and said[-1:] == [its] and any(c in before[-5:] for c in TANWIN)):
            continue
        at = placements[i].start * backend.stride_s
        a, b = round((at + d) / check.stride_s), round(at / check.stride_s)
        if not its or {int(k) for k in other[a:b]} - {check.blank} != {its}:
            continue
        # The word before has had its own last letter by then.
        lo = max(0, round((placements[i - 1].start * backend.stride_s - 0.2) / check.stride_s))
        heard = [int(k) for t, k in enumerate(other[lo:a + 3], lo) if k != check.blank and (t == lo or other[t - 1] != k)]
        if heard.count(its) <= said.count(its) or said[-1:] != [its] and said[-1:] != heard[-2:-1]:
            continue
        if energy is None or energy.quietest(at + d, at) > energy.level(max(0.0, at + d - 2), at) - JOINED_DB:
            out.append(i)
    return out


@lru_cache(maxsize=8)  # a voice's clips ask for the same surah up to 286 times
def _surah_words(surah, db_path, spoken_ends=True):
    return tuple(surah_words(surah, db_path, spoken_ends=spoken_ends))


_STOPPED_T = re.compile("\u0629(?=[^\u0621-\u064a]*$)")


def _spoken_forms(route, forms, whole, by_sound=False):
    """The route's words as said in it: a last letter merges only into the word that is said next.

    A reciter who stops after "lahum" and says it again (Al-Shatri 50:35) has said its mim. `by_sound`,
    for a model that hears what is said: a nun is not heard before a ya or waw ("an yakhafa" is
    "ay-yakhafa"), though the text puts no shadda on those, and "lahu" stopped on is "lah"."""
    forms, whole = ({(w.ayah, w.pos): w.text for w in words} for words in (forms, whole))
    out = []
    for w, after in zip(route, [*route[1:], None]):
        if w.ayah and w.kind == "verse":
            on = after is not None and after.kind == "verse" and (after.ayah, after.pos) == (w.ayah, w.pos + 1)
            text = (forms if on else whole)[(w.ayah, w.pos)]
            if by_sound and on and text.endswith("\u0646") and after.text.lstrip("\u06de ")[:1] in ("\u064a", "\u0648"):
                text = text[:-1]
            if by_sound and not on:
                # At a stop the long u or i of "lahu" is not said, and the ta marbuta of "al-jannah" is a ha.
                text = _STOPPED_T.sub("\u0647", text.rstrip("\u06e5\u06e6"))
            w = replace(w, text=text)
        out.append(w)
    return out


STOP_S, STOP_DB = 0.2, 20.0  # the voice this long, this far under the voice around it: a stop
LONG_STOP_S, LONG_STOP_DB = 0.8, 35.0  # a breath, whatever the letters either side
JOINED_DB = 16.0  # a stretch no quieter than this under the voice around it is read on, without a stop
BREATH_DB = 6.0  # how much quieter another gap must be than the one at the step back to be the breath,
BREATH_S = 0.2   # and how much longer, when they are about as quiet


def _at_the_breath(route, placements, tokens, stride_s, energy=None):
    """`route` with each step back put at the clearest pause the words allow.

    Where a phrase stands twice in the verse, words said at a step back are as well one copy as the
    other: Husary's 3:55 "... fawqa lladhina kafaru [3.7 s] ila yawmi" goes on to words 17-18 and back
    to 13, though 11-12 and on reads the same and scores the same. He breathes before going back.
    A long gap can be a letter held (Alafasy 22:62, 1.2 s), so the quieter one wins first.
    `tokens(ayah, pos)` is the word's letters, None past the verse's end."""
    out = list(route)

    def pause(i):  # before word i
        a, b = placements[i - 1], placements[i]
        if not a or not b:
            return 0.0, 0.0
        lo, hi = a.end * stride_s, max(a.end + 1, b.start) * stride_s
        return energy.quietest(lo, hi) if energy else 0.0, hi - lo

    def clearer(one, other):
        louder = one[0] - other[0]
        return louder < -BREATH_DB or louder <= BREATH_DB and one[1] > other[1] + BREATH_S

    for i in range(1, len(out)):
        last, word = out[i - 1], out[i]
        if last.kind != "verse" or word.kind != "verse" or not word.ayah == last.ayah != 0 or word.pos > last.pos:
            continue
        same = lambda p, q: tokens(word.ayah, p) is not None and tokens(word.ayah, p) == tokens(word.ayah, q)
        shifts = {0: pause(i)}
        k = 0  # the words after it, as the ones that follow `last`
        while (i + k < len(out) and (out[i + k].ayah, out[i + k].pos) == (word.ayah, word.pos + k)
               and same(word.pos + k, last.pos + 1 + k)):
            k += 1
            if i + k < len(out) and (out[i + k].ayah, out[i + k].pos) == (word.ayah, word.pos + k):
                shifts[k] = pause(i + k)
        k = 0  # the words before it, as the ones that lead up to `word`
        while (i - 1 - k > 0 and (out[i - 1 - k].ayah, out[i - 1 - k].pos) == (word.ayah, last.pos - k)
               and same(last.pos - k, word.pos - 1 - k)):
            k += 1
            if (out[i - 1 - k].ayah, out[i - 1 - k].pos) == (word.ayah, last.pos - k):
                shifts[-k] = pause(i - k)
        best = 0
        for k in shifts:
            if clearer(shifts[k], shifts[best]):
                best = k
        if not best:
            continue
        moved = list(out)
        for j in range(best):
            moved[i + j] = replace(out[i + j], pos=last.pos + 1 + j)
        for j in range(-best):
            moved[i - 1 - j] = replace(out[i - 1 - j], pos=word.pos - 1 - j)
        if {(w.ayah, w.pos) for w in moved} == {(w.ayah, w.pos) for w in out}:  # no word goes unsaid
            out = moved
    if out == list(route):
        return route
    said, own = set(), {w.ayah for w in route if not w.inserted}
    for i, w in enumerate(out):
        if w.kind == "verse" and w.ayah in own:
            out[i] = replace(w, inserted=(w.ayah, w.pos) in said)
            said.add((w.ayah, w.pos))
    return out


def _without_false_starts(route, placements, heard_by):
    """`route` less the broken-off words that were none, or itself: the word's own first letters had been
    taken for a first try at it (Alafasy 3:195 "jannatin", then timed from its t), or one held letter.
    A first try is two letters or more, and then both models hear those and the whole word after them."""
    drop = set()
    for i, w in enumerate(route[:-1]):
        if w.kind != "fragment" or not placements[i] or not placements[i + 1]:
            continue
        lo, hi = (t * heard_by[0][1].stride_s for t in (placements[i].start, placements[i + 1].end))
        for emissions, b in heard_by:
            near = emissions[max(0, round((lo - 0.2) / b.stride_s)):round(hi / b.stride_s), :b.star].argmax(axis=1)
            heard = [k for k in near.tolist() if k != b.blank]
            rest, said = iter(heard), [*b.tokens(w.text), *b.tokens(route[i + 1].text)]
            if len(b.tokens(w.text)) < 2 or not all(any(k == letter for k in rest) for letter in said):
                drop.add(i)
    return [w for i, w in enumerate(route) if i not in drop] if drop else route


def _misspelt(route, row_of, heard_by):
    """Letters both models heard and no word of the route has, and words neither heard."""
    first, second = ([(kind, at * b.stride_s if kind == "heard" else at, n)
                      for kind, at, n in spelling.mismatches(e, b, route)] for e, b in heard_by)
    out = []
    for kind, at, n in first:  # within a second, or a word, of the same in the other's
        near = 1
        if any(k == kind and abs(a - at) <= near for k, a, _ in second):
            out.append({"kind": kind, "letters": n,
                        **({"atS": round(at, 1)} if kind == "heard" else {"word": row_of.get(at)})})
    return out


def align_surah(surah, audio_path, primary, check=None, third=None, db_path=DEFAULT_DB,
                align_cfg=AlignConfig(), route_cfg=None, log=lambda *_: None,
                emissions=None, check_emissions=None, audio=None, ayahs=None, lead_words=0):
    """One surah's alignment record. `audio` (16 kHz, already decoded) replaces `audio_path`, and
    `ayahs` limits the text to those verses: one verse clip (see align_clips). Such a clip can open
    on the words before its verse said again (Minshawi's Mujawwad 1:4 begins at 1:2): with
    `lead_words`, up to that many are offered to the route search."""
    if route_cfg is None:
        route_cfg = RouteConfig(**getattr(primary, "route", {}))
    if audio is None:
        audio = decode_audio(audio_path)
    stride = primary.stride_s
    if emissions is None:
        emissions = primary.emissions(audio)
    if ayahs is not None and primary.spells:
        # Every letter it hears before the verse's first word is likely that word's own: Abdul Basit
        # holds the ya of "ya ayyuha" 2 s, and a stray letter further on was as good a start (83 verses).
        align_cfg = replace(align_cfg, first_lead_cost=route_cfg.min_support)
    # What was said (openings, repeats) is decided on bare letters; only then are the words
    # placed in their spoken idgham forms (text.spoken). The forms move where a merged word
    # starts, and fed to the route search or the support test below they also tip close
    # calls between explanations of the same audio (a repeated verse read as a basmala, a
    # repeat across two verses that no verse slice can hold).
    if check is not None and check_emissions is None:
        check_emissions = check.emissions(audio)
    spoken_words = surah_words(surah, db_path, merged=False)
    leads = []
    if ayahs is not None and lead_words:
        earlier = [replace(w, inserted=True) for w in spoken_words if w.ayah < min(ayahs)]
        for back in range(1, min(lead_words, len(earlier)) + 1):
            if back <= route_cfg.max_phrase or earlier[-back].pos == 1:
                leads.append((f"lead:{back}", earlier[-back:]))
    route, placements, report = resolve_route(
        emissions, primary, [w for w in spoken_words if ayahs is None or w.ayah in ayahs],
        stride, align_cfg, route_cfg, log, check=None if check is None else (check_emissions, check), leads=leads
    )

    # An insertion both models do not support (each must explain the audio better with it than
    # without) was an artefact of the search: take it out and align again.
    for _ in range(3):
        unsupported = []
        for block in inserted_blocks(route):
            gain = block_gain(emissions, primary, route, placements, block, stride, route_cfg)
            check_gain = None if check is None else block_gain(
                check_emissions, check, route, placements, block, stride, route_cfg)
            if gain is None or min(gain, gain if check_gain is None else check_gain) <= route_cfg.min_support:
                unsupported.append(block)
        if not unsupported:
            break
        drop = {i for first, last in unsupported for i in range(first, last + 1)}
        route = [w for i, w in enumerate(route) if i not in drop]
        placements = align_route(emissions, primary.blank, primary.star,
                                 [primary.tokens(w.text) for w in route], stride, align_cfg)

    if ayahs is not None and check is not None and primary.spells and check.spells:
        both = [(emissions, primary), (check_emissions, check)]
        route = reorder(route, both)
        if any(m["kind"] == "heard" for m in _misspelt(route, {}, both)):
            route = reorder(route, both, left_over=True)
        route = said_again(route, both, lambda words: _spoken_forms(
            words, _surah_words(surah, db_path), _surah_words(surah, db_path, False), by_sound=True))
        heard = any(m["kind"] == "heard" for m in _misspelt(route, {}, both))
        if heard:
            near = range(min(ayahs) - 1, max(ayahs) + 2)
            route = with_neighbours(route, both, [w for w in spoken_words if w.ayah in near], ayahs)
        if heard or any(w.inserted for w in route):
            near = range(min(ayahs) - VERSES_BEFORE, max(ayahs) + VERSES_AFTER + 1)
            route = with_neighbours(route, both, [w for w in spoken_words if w.ayah in near], ayahs, WHOLE_VERSES)
        if third is not None and len(ayahs) == 1:
            route = heard_by_one(route, both, [w for w in spoken_words if w.ayah in ayahs],
                                 lambda: (third.emissions(audio), third))
        route = whole_words(route, both)

    def placed(route):
        route = _spoken_forms(route, _surah_words(surah, db_path), _surah_words(surah, db_path, False),
                              by_sound=primary.spells)
        return route, align_route(emissions, primary.blank, primary.star, [primary.tokens(w.text) for w in route],
                                  stride, replace(align_cfg, whole=ayahs is not None))

    energy = Energy(audio)
    route, placements = placed(route)
    if check is not None and primary.spells and check.spells:
        kept = _without_false_starts(route, placements, [(emissions, primary), (check_emissions, check)])
        if kept is not route:
            route, placements = placed(kept)
    if ayahs is not None and primary.spells:
        letters_of = {(w.ayah, w.pos): primary.tokens(w.text) for w in spoken_words}
        breathed = _at_the_breath(route, placements, lambda a, p: letters_of.get((a, p)), stride, energy)
        if breathed is not route:
            route, placements = placed(breathed)

    path, placements = placements, _first_sounds(
        emissions, primary, route, placements, None if check is None else (check_emissions, check), energy)
    placements = _after_the_stop(emissions, primary, placements, route, energy,
                                 None if check is None else (check_emissions, check))
    # Heard outright, where the path had a choice: no question for the third model ("may yasha'",
    # whose long merged ya the others start the word after).
    heard_start = {i for i, (a, b) in enumerate(zip(path, placements)) if a and a.start != b.start}

    # Words with no tokens (rare) take the position of their predecessor.
    spans, previous = [], 0
    for p in placements:
        if p:
            spans.append((_ms(p.start, stride), _ms(p.end, stride), p.score))
            previous = _ms(p.end, stride)
        else:
            spans.append((previous, previous, 0.0))

    edges = {}
    for first, last in crosscheck.verse_runs(route):
        start_s, end_s = spans[first][0] / 1000, spans[last][1] / 1000
        level = energy.level(start_s, end_s)
        before = spans[first - 1][1] / 1000 if first else 0.0
        after = spans[last + 1][0] / 1000 if last + 1 < len(route) else len(audio) / 16000
        edges[first] = (energy.onset(start_s, before, level), energy.offset(end_s, after, level))

    rows, openings, runs = [], [], []
    row_of = {}  # route index -> index into `rows` (spoken openings have none)
    for first, last in crosscheck.verse_runs(route):
        word = route[first]
        start_ms, end_ms = spans[first][0], spans[last][1]
        onset, offset = edges[first]
        if word.ayah == 0:
            openings.append({"kind": word.kind, "startMs": start_ms, "endMs": end_ms,
                             "onsetMs": round(onset * 1000), "offsetMs": round(offset * 1000),
                             "before": len(rows)})
            continue
        first_row = len(rows)
        for i in range(first, last + 1):
            if route[i].kind == "fragment":
                continue  # a broken-off word: it shapes the alignment, but is not a word of the verse
            row_of[i] = len(rows)
            rows.append([route[i].ayah, route[i].pos, spans[i][0], spans[i][1], round(spans[i][2], 2)])
        runs.append({"ayah": word.ayah, "first": first_row, "last": len(rows) - 1,
                     "onsetMs": round(onset * 1000), "offsetMs": round(offset * 1000)})

    record = {
        "durationMs": round(len(audio) / 16),
        "words": rows,
        "runs": runs,
        "openings": openings,
        "review": {
            "inserted": [],
            "unexplainedSpeech": [{"word": a, "atS": s, "runs": n} for a, s, n in report.unresolved],
            "weakWords": [row_of[i] for i, (s, e, sc) in enumerate(spans)
                          if i in row_of and (sc < WEAK_SCORE or e - s < SHORT_MS)],
        },
    }
    if check is not None and check_emissions is None:
        check_emissions = check.emissions(audio)
    for first, last in inserted_blocks(route):
        word = route[first]
        gain = block_gain(emissions, primary, route, placements, (first, last), stride, route_cfg)
        check_gain = None if check is None else block_gain(
            check_emissions, check, route, placements, (first, last), stride, route_cfg)
        record["review"]["inserted"].append({
            "kind": "opening" if word.ayah == 0 else "repeat",
            "what": word.kind if word.ayah == 0 else f"{word.ayah}:{word.pos}-{route[last].ayah}:{route[last].pos}",
            "words": last - first + 1,
            "atS": round(spans[first][0] / 1000, 1),
            "gain": None if gain is None else round(gain, 1),
            "checkGain": None if check_gain is None else round(check_gain, 1),
        })
    if check is not None and primary.spells and check.spells:
        record["review"]["misspelt"] = _misspelt(
            route, row_of, [(emissions, primary), (check_emissions, check)])
    if any(w.kind == "fragment" for w in route):
        record["review"]["brokenOff"] = [[route[i + 1].pos, spans[i][0]] for i, w in enumerate(route[:-1])
                                         if w.kind == "fragment"]
    adjusted = []
    if check is not None:
        diffs, flagged = crosscheck.compare(check, check_emissions, route, placements, stride, edges)
        record["check"] = {"model": check.name, **crosscheck.summary(diffs),
                           "discordant": [{"word": row_of[i], "diffMs": None if d is None else round(d * 1000)}
                                          for i, d in flagged if i in row_of]}
        if primary.spells and check.spells:
            sooner = {i: d for i, d in flagged if d is not None and d < 0 and i in row_of and i not in heard_start}
            for i in _merged_from_the_check(primary, check_emissions, check, route, placements, sooner, energy):
                start_ms = round((placements[i].start * stride + sooner[i] + 0.06) * 1000)
                if start_ms > spans[i - 1][0]:
                    row, prev = rows[row_of[i]], rows[row_of[i] - 1]
                    adjusted.append({"word": row_of[i], "fromMs": row[2], "toMs": start_ms, "by": [check.name]})
                    row[2] = start_ms
                    prev[3] = min(prev[3], max(prev[2] + 1, start_ms))
                    heard_start.add(i)
        big = {i: d for i, d in flagged if d is not None and abs(d) > BIG_DISAGREEMENT_S and i in row_of
               and i not in heard_start}
        if primary.spells and check.spells:
            for i in _held_starts(emissions, primary, check_emissions, check, route, placements, big):
                del big[i]
            for i in _heard_only_by_check(emissions, primary, check_emissions, check, route, placements, big):
                start_ms = round((placements[i].start * stride + big.pop(i) + 0.06) * 1000)
                if start_ms > (spans[i - 1][0] if i else 0):
                    row = rows[row_of[i]]
                    adjusted.append({"word": row_of[i], "fromMs": row[2], "toMs": start_ms, "by": [check.name]})
                    row[2] = start_ms
        if big and third is not None:
            runs_of = {}
            for first, last in crosscheck.verse_runs(route):
                for i in big:
                    if first <= i <= last:
                        runs_of[i] = first
            third_emissions = third.emissions(audio)
            primary_best = emissions[:, :primary.star].argmax(axis=1)
            third_starts, _ = crosscheck.run_starts(third, third_emissions, route, placements, stride, edges,
                                                    only=set(runs_of.values()))
            for i, d in sorted(big.items()):
                if i not in third_starts or i == runs_of[i]:
                    continue  # a run's first word is its verse's edge: left to review
                if starts_merged(route[i].text):
                    # All three models hear an idgham word start where its ghunna ends; the
                    # primary, given the doubled letter, is the one that reaches its onset.
                    continue
                primary_s = spans[i][0] / 1000
                if d < 0 and i and primary.spells and check.spells:
                    # Eight seconds of breath lie between (Minshawi's Mujawwad 11:27): the others take a letter before it.
                    said = list(primary.tokens(route[i].text))
                    first, start = next(iter(said), None), placements[i].start
                    level = energy.level(max(0.0, primary_s + d - 3), primary_s + 3)
                    if set(said) & set(primary_best[start:start + round(0.5 / stride)].tolist()) and _stopped(
                            energy, primary_s + d, primary_s, level, _closes_on(route[i - 1].text, first, primary)):
                        continue
                verdict = crosscheck.arbitrate(primary_s, primary_s + d, third_starts[i])
                if verdict and verdict[0] == "check":
                    lo = spans[i - 1][0] / 1000 if i else 0.0
                    hi = spans[i + 1][0] / 1000 if i + 1 < len(spans) else len(audio) / 16000
                    if lo < verdict[1] < hi:
                        adjusted.append({"word": row_of[i], "fromMs": spans[i][0], "toMs": round(verdict[1] * 1000),
                                         "by": [check.name, third.name]})
                        for row, k in ((rows[row_of[i]], i),):
                            row[2] = round(verdict[1] * 1000)
                            row[3] = max(row[3], row[2] + 20)
            record["check"]["adjusted"] = adjusted
            record["check"]["thirdModel"] = third.name
    if check is not None and ayahs is not None:
        record["check"]["diffsS"] = [float(d) for d in diffs]  # align_clips merges the summary from these
    return record
