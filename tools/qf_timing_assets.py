"""Keep Quran.com timings out of release assets without waiving other deltas.

Six voices shipped with them until quran-v65, had none in the asset while the app downloaded them
(to quran-v80), and since then carry our own alignment of the same recordings.
`data/qf-timing-transition.json` pins the exact corpora that left and the exact ones that ship."""
import hashlib
import json

QF_TIMING_SLUGS = frozenset({
    "Alafasy_128kbps", "Husary_64kbps", "Abdul_Basit_Murattal_64kbps",
    "Minshawy_Murattal_128kbps", "Abdurrahmaan_As-Sudais_192kbps", "Hani_Rifai_192kbps",
})
DELIVERY = "none: no Quran.com timings are bundled or downloaded"


def corpus_digest(rows):
    """Bind every occurrence, boundary, onset, and row identity with a small manifest."""
    values = [[*key, value["payloadHash"]] for key, value in sorted(rows.items())]
    return hashlib.sha256(json.dumps(values, separators=(",", ":")).encode()).hexdigest()


def retired_rows(rows, manifest):
    """The Quran.com corpora in `rows`: all of them, exactly, or none (another source's times)."""
    ours = {key: value for key, value in rows.items() if key[0] in QF_TIMING_SLUGS}
    exact = len(ours) == manifest["removedTimingRows"] and corpus_digest(ours) == manifest["removedTimingsSha256"]
    return ours if exact else {}


def verify_asset_transition(before, after, manifest):
    """`before` without the retired corpora: what is there now is new, not an edit of theirs.

    Everything `after` ships is pinned, so the normal delta gate judges the rest."""
    if manifest.get("schemaVersion") != 2 or manifest.get("delivery") != DELIVERY:
        raise ValueError("Invalid timing delivery manifest")
    if len(after) != manifest["shippedTimingRows"] or corpus_digest(after) != manifest["shippedTimingsSha256"]:
        raise ValueError("Bundled timing corpus does not match its delivery manifest")
    retired = retired_rows(before, manifest)
    if any(after.get(key) == value for key, value in retired.items()):
        raise ValueError("Quran.com timings remain in the public database asset")
    return {key: value for key, value in before.items() if key not in retired}
