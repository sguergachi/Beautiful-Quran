"""What a phoneme model heard, letter by letter, against the words an alignment says were spoken.

The route search only looks where the aligned words leave speech unexplained. This looks everywhere,
after it: letters heard that the route has no word for (a repeat missed), or words the route has that
nobody said (one made up). Only meaningful for a model that spells what it hears near perfectly.
"""

from __future__ import annotations

import numpy as np

SWAP = 1.5  # one letter taken for another: cheaper than dropping one and adding one
MIN_LETTERS = 3


def heard(emissions, blank, star):
    """The letters of the best path: [(token, frame)]."""
    out, prev = [], blank
    for t, token in enumerate(emissions[:, :star].argmax(axis=1)):
        if token != prev and token != blank:
            out.append((int(token), t))
        prev = token
    return out


def mismatches(emissions, backend, route, min_letters=MIN_LETTERS):
    """Runs of at least `min_letters` letters only heard, or only written: [("heard"|"written", frame
    or route index, how many)], in order."""
    ear = heard(emissions, backend.blank, backend.star)
    page = [(token, i) for i, word in enumerate(route) for token in backend.tokens(word.text)]
    n, m = len(ear), len(page)
    letters = np.array([token for token, _ in page])
    steps = np.arange(m + 1)
    cost = np.empty((n + 1, m + 1))
    cost[0] = steps
    for i in range(1, n + 1):
        row = cost[i]
        row[0] = i
        row[1:] = np.minimum(cost[i - 1, :-1] + SWAP * (letters != ear[i - 1][0]), cost[i - 1, 1:] + 1)
        row[:] = np.minimum.accumulate(row - steps) + steps  # letters only written
    ops, i, j = [], n, m
    while i or j:
        if i and j and cost[i, j] == cost[i - 1, j - 1] + SWAP * (letters[j - 1] != ear[i - 1][0]):
            i, j = i - 1, j - 1
            ops.append(None)
        elif i and cost[i, j] == cost[i - 1, j] + 1:
            i -= 1
            ops.append(("heard", ear[i][1]))
        else:
            j -= 1
            ops.append(("written", page[j][1]))
    out, run = [], []
    for op in ops[::-1] + [None]:
        if op and (not run or run[0][0] == op[0]):
            run.append(op)
            continue
        if len(run) >= min_letters:
            out.append((run[0][0], run[0][1], len(run)))
        run = [op] if op else []
    return out
