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

try:
    from numba import njit
except ImportError:  # the same loops, slowly: enough for the tests
    def njit(**_):
        return lambda f: f

JUMP = 12.0       # log-likelihood a step back must earn with each model, as RouteConfig.min_support
MIN_BETTER = 6.0  # what a new order must gain over the route, both models together
MAX_WORSE = 6.0   # and how much of that one model may give up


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


def with_neighbours(route, heard_by, around):
    """`route`, or the clip told with words of the verses either side, if that explains it better.

    A reciter may go on past the verse and come back to it in the same clip (Ash-Shuraym 81:17 runs
    into 81:18, then says 81:17 again) or take up the end of the one before. The verse's own words
    are then all the route could offer for them, and it offers false repeats. `around` is the words
    of the verse and its neighbours in order; every word of the verse itself must still be said."""
    own = {w.ayah for w in route if w.kind == "verse"}
    if len(own) != 1 or any(w.kind != "verse" for w in route):
        return route
    place = {(w.ayah, w.pos): i for i, w in enumerate(around)}

    def explained(words):
        at = [place[(w.ayah, w.pos)] for w in words]
        breaks = sum(b != a + 1 for a, b in zip(at, at[1:]))
        return np.array([_trellis(e, b.blank, [t for t in (b.tokens(w.text) for w in words) if t], np.inf)[2]
                         - JUMP * breaks for e, b in heard_by])

    needed = {(w.ayah, w.pos) for w in around if w.ayah in own}
    floor = explained(route)
    best, kept = floor + MIN_BETTER, route
    for emissions, backend in heard_by:
        order = best_order(emissions, backend.blank, [backend.tokens(w.text) for w in around], anywhere=True)
        words, said = [], set()
        for i in order or ():
            key = (around[i].ayah, around[i].pos)
            words.append(replace(around[i], inserted=around[i].ayah not in own or key in said))
            said.add(key)
        if not needed <= said or not said - needed:
            continue
        score = explained(words)
        if (score > floor + MIN_BETTER).all() and score.sum() > best.sum():
            best, kept = score, words
    return kept
