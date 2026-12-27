"""The best order in which a verse's words were said, going back allowed anywhere, in one pass.

The route search (route.py) looks where speech is left unexplained and tries what could be there; in
a long verse with several restarts it settles for a near miss now and then (Al-Shatri: 33 verses of
the 1,876 he goes back in). Here the whole verse is one Viterbi pass in which any word may be
followed by itself or a word before it, at a price. Each model proposes its own best order, and one
replaces the route only if both together explain the audio better by it.
"""

from __future__ import annotations

from dataclasses import replace

import numpy as np

from . import spelling

try:
    from numba import njit
except ImportError:  # the same loops, slowly: enough for the tests
    def njit(**_):
        return lambda f: f

JUMP = 12.0       # log-likelihood a step back must earn with each model, as RouteConfig.min_support
MIN_BETTER = 6.0  # what a new order must gain over the route, both models together
MAX_WORSE = 6.0   # and how much of that one model may give up
# What words of verses further off than the next must gain with each model: whole verses said, never a
# few letters that pass for a word somewhere.
WHOLE_VERSES = 40.0


@njit(cache=True)
def _viterbi(heard, columns, skip, starts, last, jump, anywhere):
    """(final state, its score, where each state came from at every frame) of the best path.

    `anywhere`: it may begin and end at any word, and step ahead as well as back, at the same price."""
    frames, size = heard.shape[0], len(columns)
    came = np.empty((frames, size), np.int32)
    score = np.full(size, -np.inf)
    for w in range(len(starts) if anywhere else 1):
        score[starts[w]], score[starts[w] + 1] = heard[0, columns[starts[w]]], heard[0, columns[starts[w] + 1]]
    best = np.empty(size)
    for t in range(1, frames):
        for state in range(size):
            top, source = score[state], state
            if state and score[state - 1] > top:
                top, source = score[state - 1], state - 1
            if skip[state] and score[state - 2] > top:
                top, source = score[state - 2], state - 2
            best[state], came[t, state] = top, source
        top, source = -np.inf, 0
        if anywhere:
            for w in range(len(starts)):
                for state in (last[w], last[w] + 1):
                    if score[state] > top:
                        top, source = score[state], state
        for w in range(len(starts) - 1, -1, -1):  # the best end at or after each word
            for state in (last[w], last[w] + 1):
                if score[state] > top:
                    top, source = score[state], state
            if top - jump > best[starts[w]]:
                best[starts[w]], came[t, starts[w]] = top - jump, source
        for state in range(size):
            score[state] = best[state] + heard[t, columns[state]]
    final = size - 1 if score[size - 1] >= score[size - 2] else size - 2
    if anywhere:
        for w in range(len(starts)):
            for state in (last[w], last[w] + 1):
                if score[state] > score[final]:
                    final = state
    return (final if score[final] > -np.inf else -1), score[final], came


def _trellis(emissions, blank, words, jump, anywhere=False):
    """The path through `words` (token lists), one after another, a step back costing `jump`.

    States are CTC's: a blank before each token, the token, and one closing blank. A step back goes
    from a word's last token, or the blank after it, to the blank before a word at or before it."""
    tokens = [t for w in words for t in w]
    columns = np.full(2 * len(tokens) + 1, blank)
    columns[1::2] = tokens
    ends = np.cumsum([len(w) for w in words])
    starts = 2 * (ends - np.array([len(w) for w in words]))  # the blank each word opens on
    skip = np.zeros(len(columns), np.bool_)                  # token straight to a different token
    skip[3::2] = columns[3::2] != columns[1:-2:2]
    return starts, *_viterbi(np.asarray(emissions, np.float64), columns, skip, starts, 2 * ends - 1, float(jump), anywhere)


def best_order(emissions, blank, words, jump=JUMP, anywhere=False):
    """Indices into `words` (token lists) in the order said, or None if they cannot fit."""
    if not words or any(not w for w in words) or not len(emissions):
        return None
    starts, state, _, came = _trellis(emissions, blank, words, jump, anywhere)
    if state < 0:
        return None
    opening = {int(s) + 1: w for w, s in enumerate(starts)}  # a word's first token: it is being said
    order = []
    for t in range(len(emissions) - 1, -1, -1):
        previous = came[t, state] if t else -1
        if previous != state and state in opening:
            order.append(opening[state])
        state = previous
    return order[::-1]


def _steps_back(words):
    return sum(b.pos <= a.pos for a, b in zip(words, words[1:]) if a.kind == b.kind == "verse")


def _explained(route, heard_by):
    """Each model's score of the whole clip said as `route`, less the price of its steps back."""
    out = []
    for emissions, backend in heard_by:
        words = [t for t in (backend.tokens(w.text) for w in route) if t]
        out.append(_trellis(emissions, backend.blank, words, np.inf)[2] - JUMP * _steps_back(route))
    return np.array(out)


def reorder(route, heard_by, left_over=False):
    """`route`, or the same verse's words in an order both models together find clearly better.

    `heard_by` is [(emissions, backend)] of the two models. Only for a clip that holds one verse and
    nothing else; the first time a word is said it is the verse's own, then an insertion.
    `left_over`: both heard letters `route` has no word for. Something was said there, so one model
    may give up any amount if the other gains it back with a step's price from each to spare
    (Ash-Shuraym 44:37, 1-3 said twice, the first time faintly)."""
    if len({w.ayah for w in route}) != 1 or not route[0].ayah:
        return route
    verse = {}
    for w in route:
        if w.kind == "verse":
            verse.setdefault(w.pos, replace(w, inserted=False))
    verse = [verse[p] for p in sorted(verse)]
    best, kept = _explained(route, heard_by), route
    now = [w.pos for w in route if w.kind == "verse"]
    floor = best
    for emissions, backend in heard_by:
        order = best_order(emissions, backend.blank, [backend.tokens(w.text) for w in verse])
        if order is None or [verse[i].pos for i in order] == now or set(order) != set(range(len(verse))):
            continue
        said, words = set(), []
        for i in order:
            words.append(replace(verse[i], inserted=i in said))
            said.add(i)
        score = _explained(words, heard_by)
        if score.sum() > max(best.sum(), floor.sum() + MIN_BETTER) and (
                (score > floor - MAX_WORSE).all() or left_over and score.sum() > floor.sum() + 2 * JUMP):
            best, kept = score, words
    return kept


def _letters(emissions, backend):
    return np.array([token for token, _ in spelling.heard(emissions, backend.blank, backend.star)])


def _read_through(cost, tokens, ear):
    """`cost` of having heard the first i letters of `ear`, for every i, once `tokens` are said as well."""
    steps = np.arange(len(cost))
    for token in tokens:
        row = cost + 1  # written, not heard
        row[1:] = np.minimum(row[1:], cost[:-1] + spelling.SWAP * (ear != token))
        cost = np.minimum.accumulate(row - steps) + steps  # heard, not written
    return cost


def _near_steps(route):
    """`route` with the word on one side of a step back left out, or told as the one that belongs to the
    other side: "al-jannah" is not "al-jannati hum" (Alafasy 7:42), and "ay-ya musa" said on from
    the start of a phrase is not "inni", the word that follows it (Husary 28:30)."""
    verse = {w.pos: w for w in route if w.kind == "verse"}
    first = set()
    for i, w in enumerate(route):  # where each word of the verse is first said
        if w.kind == "verse" and w.pos not in first:
            first.add(w.pos)
            verse[w.pos] = replace(w, inserted=False)

    def told(words):
        said, out = set(), []
        for w in words:
            out.append(replace(w, inserted=w.pos in said) if w.kind == "verse" else w)
            said.add(w.pos)
        return out if first <= {w.pos for w in words if w.kind == "verse"} else None

    for i in range(1, len(route)):
        last, word = route[i - 1], route[i]
        if last.kind != "verse" or word.kind != "verse" or word.pos > last.pos:
            continue
        options = [[*route[:i - 1], *route[i:]]]
        if word.pos > 1:
            options.append([*route[:i - 1], verse[word.pos - 1], *route[i:]])
        if last.pos + 1 in verse:
            options.append([*route[:i], verse[last.pos + 1], *route[i + 1:]])
        yield from filter(None, map(told, options))


def said_again(route, heard_by, spoken):
    """`route` with the word or two that were said twice where `reorder` found the price of a step too high.

    One word said again has few letters to pay for the step with, and one model of the two may have
    caught only its tail (Alafasy 9:50 "wa yatawallaw", the second time w-l-w to one of them). Here the
    letters themselves decide: each model's, against the words'. With the word in the route twice, both
    must miss fewer, or one so many fewer that the other may miss one or two more; and the sound itself,
    the step's price paid, must be explained no worse. A step already there may begin a word earlier,
    or come a word sooner.
    `spoken(route)` gives the words as they are said one after the other."""
    if len({w.ayah for w in route}) != 1 or not route[0].ayah:
        return route
    ears = [(backend, _letters(emissions, backend)) for emissions, backend in heard_by]

    def missed(words):
        return np.array([_read_through(np.arange(len(ear) + 1.0), [t for w in words for t in b.tokens(w.text)], ear)[-1]
                         for b, ear in ears])

    for _ in range(4):  # of these there are one or two in a verse
        said = spoken(route)
        now, gains = missed(said), {}
        if now.min() < 1 or now.sum() < 2:
            break
        for (b, ear), least in zip(ears, now):
            tokens = [b.tokens(w.text) for w in said]
            ahead = [np.arange(len(ear) + 1.0)]
            for t in tokens:
                ahead.append(_read_through(ahead[-1], t, ear))
            behind = [np.arange(len(ear) + 1.0)]
            for t in tokens[::-1]:
                behind.append(_read_through(behind[-1], t[::-1], ear[::-1]))
            behind = [x[::-1] for x in behind[::-1]]
            for i, word in enumerate(route):
                if word.kind != "verse":
                    continue
                for k in (1, 2, 3):  # said again after word i: the words up to it
                    block = route[i - k + 1:i + 1] if i - k + 1 >= 0 else []
                    if any(w.kind != "verse" or w.pos != word.pos - k + 1 + j for j, w in enumerate(block)) or not block:
                        break
                    letters = [t for w in range(i - k + 1, i + 1) for t in tokens[w]]
                    if len(letters) < 2:
                        continue  # one letter twice is one letter held ("li-qawmil-la", Husary 23:44)
                    cost = (_read_through(ahead[i + 1], letters, ear) + behind[i + 1]).min()
                    gains.setdefault((i, tuple(block)), []).append(least - cost)
                if i and route[i - 1].kind == "verse" and 1 < word.pos <= route[i - 1].pos:  # the step back, a word earlier
                    block = next(w for w in route if w.kind == "verse" and w.pos == word.pos - 1)
                    cost = (_read_through(ahead[i], b.tokens(block.text), ear) + behind[i]).min()
                    gains.setdefault((i - 1, (block,)), []).append(least - cost)

        found = None
        floor = _explained(said, heard_by).sum()
        for words in _near_steps(route):
            told = spoken(words)
            gain = now - missed(told)
            if not (gain >= 0).all() or gain.sum() < 1:
                continue
            better = _explained(told, heard_by).sum() - floor
            if better > 0 and (found is None or (gain.sum(), better) > found[0]):
                found = (gain.sum(), better), words
        for (i, block), gain in sorted(gains.items(), key=lambda g: -sum(g[1]))[:8]:
            if sum(gain) < 0:  # the words' own forms here: as said in their new place, they may fit better
                break
            words = [*route[:i + 1], *(replace(w, inserted=True) for w in block), *route[i + 1:]]
            told = spoken(words)
            gain = now - missed(told)
            if not (gain >= 1).all() and not (gain.sum() >= 4 and gain.min() >= -2):
                continue
            better = _explained(told, heard_by).sum() - floor
            if better >= -1 and (found is None or (gain.sum(), better) > found[0]):
                found = (gain.sum(), better), words
        if not found:
            break
        route = found[1]
    return route


def with_neighbours(route, heard_by, around, ayahs=None, min_better=MIN_BETTER):
    """`route`, or the clip told with words of the verses either side, if that explains it better.

    A reciter may go on past the verse and come back to it in the same clip (Ash-Shuraym 81:17 runs
    into 81:18, then says 81:17 again) or take up the end of the one before. The verse's own words
    are then all the route could offer for them, and it offers false repeats. `around` is the words
    of the verse and its neighbours in order; every word of the verse itself must still be said. `ayahs`
    says which verse the clip is of, where the route already holds words of another (Al-Ajmi 70:10
    reads 10, then 6 to 10: the route had a stretch before verse 10 and missed its first reading)."""
    own = set(ayahs or {w.ayah for w in route if w.kind == "verse"})
    place = {(w.ayah, w.pos): i for i, w in enumerate(around)}
    whole = [w for w in route if w.kind != "fragment"]  # a broken-off word earns the route nothing here
    if len(own) != 1 or any(w.kind != "verse" or (w.ayah, w.pos) not in place for w in whole):
        return route

    def explained(words):
        at = [place[(w.ayah, w.pos)] for w in words]
        breaks = sum(b != a + 1 for a, b in zip(at, at[1:]))
        return np.array([_trellis(e, b.blank, [t for t in (b.tokens(w.text) for w in words) if t], np.inf)[2]
                         - JUMP * breaks for e, b in heard_by])

    needed = {(w.ayah, w.pos) for w in around if w.ayah in own}
    floor = explained(whole)
    best, kept = floor + min_better, route
    for emissions, backend in heard_by:
        order = best_order(emissions, backend.blank, [backend.tokens(w.text) for w in around], anywhere=True)
        words, said = [], set()
        for i in order or ():
            key = (around[i].ayah, around[i].pos)
            words.append(replace(around[i], inserted=around[i].ayah not in own or key in said))
            said.add(key)
        if not needed <= said or (not said - needed and min_better <= MIN_BETTER):
            continue  # the verse's own words alone are `reorder`'s, but for a clip that opens in mid-verse
        score = explained(words)
        if (score > floor + min_better).all() and score.sum() > best.sum():
            best, kept = score, words
    return kept


ONE_EAR = 24.0  # what a repeat only the first model hears must gain with it, before the third is asked


def heard_by_one(route, heard_by, words, third_ear):
    """`route`, or the order the first model alone hears, if the third model bears it out.

    The second (quran-phoneme-w2v-bert) can fall silent through a whole repeat, or skip to where the
    reading goes on: Noreen Siddique 28:80 says ten words again and it writes four letters. Its veto
    then keeps out what is plainly said. `words` are the verse's own, `third_ear()` the third model's
    (emissions, backend), asked for only where it matters. The whole order is tried first, then the
    order less any one of its steps back."""
    own = {(w.ayah, w.pos): i for i, w in enumerate(words)}
    whole = [w for w in route if w.kind != "fragment"]
    if len({w.ayah for w in words}) != 1 or any((w.ayah, w.pos) not in own for w in whole):
        return route

    def gain(order, emissions, backend):
        def explained(indices):
            letters = [t for t in (backend.tokens(words[i].text) for i in indices) if t]
            return _trellis(emissions, backend.blank, letters, np.inf)[2]
        return explained(order) - explained(now)

    now = [own[w.ayah, w.pos] for w in whole]
    (first, primary), (second, check) = heard_by
    order = best_order(first, primary.blank, [primary.tokens(w.text) for w in words])
    if not order or len(order) <= len(now) or set(order) != set(range(len(words))):
        return route
    if gain(order, first, primary) < ONE_EAR or gain(order, second, check) > 0:
        return route
    cuts = [i for i in range(1, len(order)) if order[i] <= order[i - 1]]
    tried = [order]
    for cut in cuts:  # less this step back: straight on from the word before the one gone back to
        head = order[:cut]
        while head and head[-1] >= order[cut]:
            head.pop()
        if head and head[-1] == order[cut] - 1 and len(head) + len(order) - cut > len(now):
            tried.append(head + order[cut:])
    for indices in tried:
        if gain(indices, first, primary) >= ONE_EAR and gain(indices, *third_ear()) > 0:
            said, out = set(), []
            for i in indices:
                out.append(replace(words[i], inserted=i in said))
                said.add(i)
            return out
    return route


def whole_words(route, heard_by):
    """`route`, its broken-off words made whole where both models hear them so: a word said to its end,
    then said again, is a repeat (Al-Muaiqly 34:16 "jannatayni, jannatayni")."""
    for i, w in enumerate(route[:-1]):
        after = route[i + 1]
        if w.kind != "fragment" or after.kind != "verse":
            continue
        said = [*route[:i], after, replace(after, inserted=True), *route[i + 2:]]
        # Both are one restart: `_explained` prices only the whole word's.
        if (_explained(said, heard_by) + JUMP > _explained(route, heard_by)).all():
            route = said
    return route
