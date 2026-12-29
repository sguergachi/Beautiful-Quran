"""Unit tests for build_db timing cleanup — driven by timing_patch_cases/.

Runnable in-repo with no network or CTC cache:

    python3 tools/test_build_db.py

Every Timings Lab / GitHub timing patch that is fixed *systematically* must
land a case under ``tools/timing_patch_cases/``. The case encodes the broken
input and the expected post-pipeline shape — that is the patch verification.
See ``tools/timing_patch_cases/README.md``.
"""
from __future__ import annotations

import hashlib
import json
import sqlite3
import subprocess
import sys
import tempfile
import unicodedata
from pathlib import Path
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
sys.path.insert(0, str(TOOLS))
from build_db import (  # noqa: E402
    AUDIO_ONSETS_DIR,
    QCF_V2_FIRST_CODEPOINT,
    CLIP_ALIGNED_RECITERS,
    OWN_ALIGNMENT_IDS,
    RECITERS,
    YASSER_RECITER_ID,
    adjust_qdc_segments,
    apply_boundary_repair,
    apply_clocked_timing_repair,
    apply_one_utterance,
    apply_timing_repairs,
    assert_qcf_v2_runs,
    boundary_conflicts,
    clean_qdc_artifacts,
    collapse_invented_flush_repeats,
    complete_monotonic_row,
    erases_span_repeat,
    finalize_timing_rows,
    load_audio_durations,
    load_audio_onsets,
    merge_verified_word_split,
    apply_audit_holds,
    append_new_reciter_timings,
    load_clip_alignment_timings,
    discard_false_same_position_lead,
    discard_unspoken_rewind_onset,
    declared_reciter_rows,
    false_same_position_leads,
    fragment_same_position_leads,
    hand_lead_to_previous_word,
    buckwalter_to_arabic,
    official_spelling,
    on_our_words,
    one_word_2_72,
    WORDS_IN_2_72,
    normalize_text,
    offset_for_audio_onset,
    preserve_complete_repeat_topology,
    parse_alignment_payload,
    preserve_peer_repeats,
    qua_clip_segments,
    recover_negative_opening,
    refit_displaced_rows,
    rebase_qdc_clock,
    rebase_timing_repair,
    reject_reintroduced_orphans,
    restore_flattened_resay,
    retime_late_tail,
    suspicious_pacing,
    trim_to_next_start,
)
import detect_audio_onsets as onset_detector  # noqa: E402
from qf_timing_assets import DELIVERY, QF_TIMING_SLUGS, retired_rows, verify_asset_transition  # noqa: E402
from timing_delta import (  # noqa: E402
    build_delta,
    load_corpus_bootstraps,
    load_verdict_ledger,
    make_payload,
    payload_hash,
    read_git_timing_rows,
    read_timing_rows,
    rejected_changes,
    topology_hash,
)
CASES_DIR = TOOLS / "timing_patch_cases"
VERDICTS_DIR = TOOLS / "timing_verdicts"
TIMING_SOURCES_DIR = TOOLS / "timing_sources"
PIPELINES = frozenset(
    {
        "adjust_qdc_segments",
        "boundary_repair",
        "clean_qdc_artifacts",
        "clock_shifted_repair",
        "complete_repeat_topology",
        "erases_span_repeat",
        "false_same_position_lead",
        "fragment_same_position_lead",
        "invented_flush_restore",
        "leading_silence_offset",
        "preserve_peer_repeats",
        "qdc_clock_rebase",
        "rebase_timing_repair",
        "recover_negative_opening",
        "reintroduced_orphan",
        "timing_correction",
    }
)


def segs_from_positions(positions, dur=800):
    """Contiguous segments long enough that the split-fragment merge (which
    keys on sub-word durations) never fires — position-topology tests only."""
    return [[p, i * dur, i * dur + dur] for i, p in enumerate(positions)]


def order(segs_):
    return [p for p, _, _ in segs_]


def load_cases():
    files = sorted(CASES_DIR.glob("*.json"))
    if not files:
        raise SystemExit(f"no cases in {CASES_DIR}")
    cases = []
    for path in files:
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as e:
            raise SystemExit(f"cannot parse {path.name}: {e}") from e
        data["_path"] = path.name
        cases.append(data)
    return cases


def resolve_input(case):
    if case.get("input_segments"):
        return [list(s) for s in case["input_segments"]]
    if case.get("input_positions") is not None:
        return segs_from_positions(case["input_positions"])
    raise SystemExit(f"{case.get('_path')}: need input_segments or input_positions")


def resolve_repair(case):
    if case.get("repair_segments"):
        return [list(s) for s in case["repair_segments"]]
    if case.get("repair_positions") is not None:
        return segs_from_positions(case["repair_positions"])
    raise SystemExit(
        f"{case.get('_path')}: erases_span_repeat needs repair_segments or repair_positions"
    )


def check_expected(case, got_segs):
    """Return (ok, detail). Prefer full segments when expected_segments is set."""
    if case.get("expected_invalid"):
        return (
            (True, None)
            if got_segs is None
            else (False, f"want invalid row, got segments {got_segs}")
        )
    if case.get("expected_segments") is not None:
        want = [list(s) for s in case["expected_segments"]]
        got = [list(s) for s in got_segs]
        if got == want:
            return True, None
        return False, f"want segments {want}\n        got  segments {got}"
    if case.get("expected_positions") is not None:
        want = case["expected_positions"]
        got = order(got_segs)
        if got == want:
            return True, None
        return False, f"want positions {want}\n        got  positions {got}"
    raise SystemExit(
        f"{case.get('_path')}: need expected_segments or expected_positions"
    )


def run_pipeline(case, segs):
    pipeline = case.get("pipeline") or "clean_qdc_artifacts"
    if pipeline not in PIPELINES:
        raise SystemExit(
            f"{case.get('_path')}: unknown pipeline {pipeline!r}; "
            f"supported: {sorted(PIPELINES)}"
        )
    if pipeline == "clean_qdc_artifacts":
        stats = {
            "merged_splits": 0,
            "dropped_strays": 0,
            "noncontiguous_orphans": 0,
            "gap_phantoms": 0,
        }
        return clean_qdc_artifacts(
            segs, stats, case.get("recover_singleton_gap", False)
        )
    if pipeline == "recover_negative_opening":
        recovered, _ = recover_negative_opening(segs)
        return recovered
    if pipeline == "adjust_qdc_segments":
        stats = {
            "zero_len": 0,
            "clamped": 0,
            "repeats": 0,
            "opening_shift": 0,
            "merged_splits": 0,
            "dropped_strays": 0,
            "noncontiguous_orphans": 0,
            "gap_phantoms": 0,
        }
        n_words = case.get("n_words") or max(p for p, _, _ in segs)
        words = None
        if case.get("words"):
            words = {int(pos): arabic for pos, arabic in case["words"].items()}
        return adjust_qdc_segments(segs, n_words, stats, words=words)
    if pipeline == "boundary_repair":
        return apply_boundary_repair(segs, resolve_repair(case), case.get("occurrence"))
    if pipeline == "fragment_same_position_lead":
        from collections import defaultdict
        cleaned = clean_qdc_artifacts(segs, defaultdict(int))
        leads = fragment_same_position_leads(segs, cleaned, case.get("reference_segments"), 0)
        return hand_lead_to_previous_word(cleaned, leads)
    if pipeline == "clock_shifted_repair":
        offset = case.get("clock_offset_ms")
        if offset is None:
            raise SystemExit(f"{case.get('_path')}: need clock_offset_ms")
        repair_has_file_clock = case.get("repair_file_clock", False)
        return apply_clocked_timing_repair(
            segs,
            resolve_repair(case),
            0 if repair_has_file_clock else offset,
            rebase=(
                not repair_has_file_clock or case.get("current_file_clock", False)
            ),
        )
    if pipeline == "complete_repeat_topology":
        n_words = case.get("n_words")
        duration = case.get("audio_duration_ms")
        if n_words is None or duration is None:
            raise SystemExit(f"{case.get('_path')}: need n_words and audio_duration_ms")
        return preserve_complete_repeat_topology(
            segs, n_words, case.get("audio_onset_ms"), duration
        )
    if pipeline == "invented_flush_restore":
        return apply_clocked_timing_repair(
            segs,
            collapse_invented_flush_repeats(segs, resolve_repair(case)),
            case.get("clock_offset_ms") or 0,
        )
    if pipeline == "reintroduced_orphan":
        return reject_reintroduced_orphans(segs, resolve_repair(case))
    if pipeline == "erases_span_repeat":
        repair = resolve_repair(case)
        got = erases_span_repeat(segs, repair)
        want = case.get("expected_erases")
        if want is None:
            raise SystemExit(f"{case.get('_path')}: need expected_erases bool")
        if got == bool(want):
            return True, None
        return False, f"want erases_span_repeat={want!r} got {got!r}"
    if pipeline == "rebase_timing_repair":
        return rebase_timing_repair(segs, resolve_repair(case))
    if pipeline == "leading_silence_offset":
        onset = case.get("audio_onset_ms")
        if onset is None:
            raise SystemExit(f"{case.get('_path')}: need audio_onset_ms")
        return offset_for_audio_onset(segs, onset)
    if pipeline == "timing_correction":
        position = case.get("correction_position")
        if case.get("correction_op") == "merge_verified_word_split":
            return merge_verified_word_split(
                segs, case["source_pair"], bool(case.get("requires_audio_verdict"))
            )
        if case.get("correction_op") == "discard_unspoken_rewind_onset":
            return discard_unspoken_rewind_onset(
                segs, case["source_window"], bool(case.get("requires_audio_verdict"))
            )
        if case.get("correction_op") == "retime_late_tail":
            return retime_late_tail(
                segs, case["source_tail"], case["starts"], bool(case.get("requires_audio_verdict"))
            )
        if case.get("correction_op") == "restore_flattened_resay":
            return restore_flattened_resay(
                segs,
                position,
                case["resay_start_ms"],
                case["next_onset_ms"],
                case["source_pair"],
                bool(case.get("requires_audio_verdict")),
            )
        if position is not None:
            return discard_false_same_position_lead(
                segs, position, bool(case.get("requires_audio_verdict")), case.get("source_pair")
            )
        positions = case.get("correction_positions")
        if positions is None:
            raise SystemExit(f"{case.get('_path')}: need correction_positions")
        return apply_one_utterance(segs, positions)
    if pipeline == "preserve_peer_repeats":
        repaired, _ = preserve_peer_repeats(segs, resolve_repair(case))
        return repaired
    if pipeline == "false_same_position_lead":
        reference = case.get("reference_segments")
        if reference is None:
            raise SystemExit(f"{case.get('_path')}: need reference_segments")
        repaired = resolve_repair(case)
        leads = false_same_position_leads(segs, repaired, reference)
        expected_leads = case.get("expected_leads")
        if expected_leads is not None and [
            list(lead) for lead in leads
        ] != expected_leads:
            raise SystemExit(
                f"{case.get('_path')}: leads {[list(l) for l in leads]} "
                f"!= expected {expected_leads}"
            )
        kept, _ = preserve_peer_repeats(
            segs, repaired, unwitnessed={lead[0] for lead in leads}
        )
        return hand_lead_to_previous_word(kept, leads)
    if pipeline == "qdc_clock_rebase":
        reference = case.get("reference_segments")
        if reference is None:
            raise SystemExit(f"{case.get('_path')}: need reference_segments")
        rebased, _ = rebase_qdc_clock(segs, reference, case.get("audio_duration_ms"))
        return rebased
    raise AssertionError("unreachable")


def check_confidence():
    words = {24: "نَصۡرُ", 25: "ٱللَّهِۗ", 26: "أَلَآ", 27: "إِنَّ", 28: "نَصۡرَ"}
    bad = [[24, 24460, 25000], [25, 25000, 25240], [26, 25240, 27200]]
    fixed = [[24, 24460, 25000], [25, 25000, 27160], [26, 27160, 28740]]
    baseline = bad + [[27, 27200, 30300], [28, 30300, 30800]]
    reference = [
        [24, 24440, 25030], [25, 25030, 27170], [26, 27170, 28740],
        [27, 28740, 30290], [28, 30290, 30790],
    ]
    conflict = [
        [24, 24460, 25000], [25, 25000, 25240], [26, 26981, 29443],
        [27, 29443, 30300], [28, 30300, 30800],
    ]
    pacing = [x[0][0] for x in suspicious_pacing(bad, words)] == [25]
    pacing &= suspicious_pacing(fixed, words) == []
    boundaries = [
        x[0] for x in boundary_conflicts(
            conflict, {"bundled": baseline, "quran-align": reference}
        )
    ] == [27]
    onset = offset_for_audio_onset([], 850) == []
    onset &= offset_for_audio_onset([[1, 850, 1_250]], 850) == [[1, 850, 1_250]]
    onset &= offset_for_audio_onset([[1, 500, 900]], 850) == [[1, 850, 900]]
    onset &= offset_for_audio_onset([[1, 500, 900]], 1_000) == [[1, 1_000, 1_001]]
    onset &= offset_for_audio_onset(
        [[1, 1_300, 2_000]], 850
    ) == [[1, 850, 2_000]]
    onset &= offset_for_audio_onset(
        [[1, 0, 4_690], [2, 4_690, 5_410], [3, 5_410, 6_290]],
        1_951,
    ) == [[1, 1_951, 4_690], [2, 4_690, 5_410], [3, 5_410, 6_290]]
    onset &= offset_for_audio_onset(
        [[1, 0, 200], [2, 1_650, 2_370]],
        1_179,
    ) == [[1, 1_179, 1_650], [2, 1_650, 2_370]]
    onset &= offset_for_audio_onset(
        [[1, 0, 20], [2, 20, 100], [3, 100, 200]],
        250,
    ) is None
    repeats = [[1, 0, 500], [2, 500, 1000], [1, 1000, 1500]]
    return pacing and boundaries and onset and boundary_conflicts(
        repeats, {"quran-align": reference}
    ) == []


def check_audio_onset_pipeline():
    normal_log = "silence_start: 0\nsilence_end: 1.179 | silence_duration: 1.179"
    eof_log = "silence_start: 0\nsilence_end: 4.101224 | silence_duration: 4.101224"
    parser = onset_detector.parse_onset(normal_log, "out_time_us=8000000") == 1_179
    parser &= onset_detector.parse_onset("no opening silence", "") == 0
    try:
        onset_detector.parse_onset(eof_log, "out_time_us=4101224")
        parser = False
    except onset_detector.IncompletePrefix:
        pass

    # An MPEG1 Layer III 128 kbps 44.1 kHz stereo frame carrying a Xing count.
    # A valid header must be followed by its next frame: ID3/payload bytes can
    # otherwise happen to look like an MPEG header and invent a huge duration.
    def frame(payload=b""):
        result = bytearray(417)  # floor(144 * 128000 / 44100)
        result[:4] = b"\xff\xfb\x90\x00"
        result[4:4 + len(payload)] = payload
        return bytes(result)

    xing = (
        b"ID3\x04\x00\x00\x00\x00\x00\x0a" + b"\x00" * 10
        + frame(b"\x00" * 32 + b"Xing" + (1).to_bytes(4, "big") + (100).to_bytes(4, "big"))
        + frame()
    )
    # 100 frames x 1152 samples at 44.1 kHz, not the 128 kbps the name implies.
    parser &= onset_detector.duration_ms(xing, 999_999) == 2_612
    cbr = frame() + frame()
    parser &= onset_detector.duration_ms(cbr, 160_000) == 10_000
    fake_header = b"\xff\xfb\x90\x00" + b"\x00" * 496 + cbr
    parser &= onset_detector.duration_ms(fake_header, 160_500) == 10_000

    with (
        patch.object(
            onset_detector,
            "fetch_prefix",
            side_effect=[(xing, 999_999)] * 3,
        ) as fetch,
        patch.object(
            onset_detector,
            "analyze_prefix",
            side_effect=[*[onset_detector.IncompletePrefix("EOF")] * 2, 9_946],
        ) as analyze,
    ):
        retry = onset_detector.detect_onset("Minshawy_Mujawwad_192kbps", (7, 13))
    retry_ok = retry == (9_946, 2_612) and [
        call.args[1] for call in analyze.call_args_list
    ] == [8, 8, 20] and [
        call.args[1] for call in fetch.call_args_list
    ] == [
        onset_detector.INITIAL_RANGE_BYTES,
        onset_detector.RETRY_RANGE_BYTES,
        onset_detector.LONG_RANGE_BYTES,
    ]

    with tempfile.TemporaryDirectory() as temp_dir:
        evidence = Path(temp_dir)
        (evidence / "Hani_Rifai_192kbps_005109.mp3").write_bytes(cbr)
        parser &= onset_detector.measure_local_duration(
            evidence, "Hani_Rifai_192kbps", (5, 109)
        ) == onset_detector.duration_ms(cbr, len(cbr))
        (evidence / "test.json").write_text(json.dumps({
            "reciterId": 1,
            "reciterSlug": "Alafasy_128kbps",
            "offsets": {"2:253": 1_179},
            "durations": {"2:253": 53_820, "2:254": 2_000},
        }))
        onsets = load_audio_onsets(evidence)
        durations = load_audio_durations(evidence)
    evidence_ok = (
        onsets == {(1, 2, 253): 1_179}
        and durations == {(1, 2, 253): 53_820, (1, 2, 254): 2_000}
    )
    # A row sitting seconds past the voice that overruns the file is displaced,
    # so it re-anchors; one already on its onset keeps its correct opening.
    displaced = [[1, 7_110, 9_000], [2, 9_000, 21_500]]
    anchored = [[1, 1_500, 2_000], [2, 2_000, 2_600]]
    rows, refitted = refit_displaced_rows(
        [(1, 2, 253, displaced), (1, 2, 254, anchored)],
        {(1, 2, 253): 21_290, (1, 2, 254): 2_400},
        {(1, 2, 253): 190, (1, 2, 254): 1_500},
    )
    physical = refitted == [(1, 2, 253)]
    physical &= json.loads(rows[0][3]) == [[1, 190, 2_080], [2, 2_080, 14_580]]
    physical &= rows[1][3] == anchored
    unknown = [[1, 260, 1_030], [2, 1_030, 2_320], [3, 2_320, 3_555]]
    rows, refitted = refit_displaced_rows(
        [(1, 88, 25, unknown)], {(1, 88, 25): 3_532}, {}
    )
    physical &= refitted == [] and rows[0][3] == unknown
    physical &= trim_to_next_start(
        [[13, 11_950, 12_550], [15, 12_540, 15_040]]
    ) == [[13, 11_950, 12_540], [15, 12_540, 15_040]]
    return parser and retry_ok and evidence_ok and physical


def check_completion_pipeline():
    words = {1: "مِن", 2: "سَمِّ", 3: "ٱلۡخِيَاطِ"}
    reference = complete_monotonic_row(
        [[1, 0, 900], [3, 910, 1_500]], 3, words
    )
    if reference != [
        [1, 0, 450], [2, 450, 900], [3, 910, 1_500]
    ]:
        return False

    rows, onsets = finalize_timing_rows(
        [
            (7, 1, 1, [[1, 0, 20], [2, 20, 100], [3, 100, 200]]),
            (7, 1, 3, [[1, 0, 100], [2, 300, 400]]),
            (
                7,
                1,
                4,
                [
                    [1, 0, 100],
                    [2, 100, 200],
                    [1, 200, 300],
                    [2, 300, 400],
                    [4, 500, 600],
                ],
            ),
        ],
        {(1, 1): 3, (1, 2): 2, (1, 3): 3, (1, 4): 4},
        {
            (7, 1, 1): reference,
            (7, 1, 2): [[1, 0, 400], [2, 400, 900]],
            (7, 1, 3): [[1, 0, 100], [2, 100, 200], [3, 200, 300]],
            (7, 1, 4): [
                [1, 0, 100],
                [2, 100, 200],
                [3, 400, 500],
                [4, 500, 600],
            ],
        },
        {
            (7, 1, 1): 1_500,
            (7, 1, 2): 1_500,
            (7, 1, 3): 1_000,
            (7, 1, 4): 1_000,
        },
        {(7, 1, 1): 250, (7, 1, 2): 500},
        {(7, 1, 3), (7, 1, 4)},
    )
    built = {
        (rid, sid, ay): json.loads(raw) for rid, sid, ay, raw in rows
    }
    return (
        onsets == {(7, 1, 1): 250, (7, 1, 2): 500}
        and built[(7, 1, 1)]
        == [[1, 250, 450], [2, 450, 900], [3, 910, 1_500]]
        and built[(7, 1, 2)]
        == [[1, 500, 900], [2, 900, 1_400]]
        and built[(7, 1, 3)]
        == [[1, 0, 100], [2, 100, 200], [3, 200, 300]]
        and order(built[(7, 1, 4)]) == [1, 2, 1, 2, 3, 4]
    )


def spoken(*runs):
    return [p for first, last in runs for p in range(first, last + 1)]


# (reciter, surah, ayah) -> the words in the order said, as both models hear them
REPEAT_ORDERS = {
    (1, 2, 14): spoken((1, 11), (7, 16)),
    (1, 4, 141): spoken((1, 18), (18, 36)),
    (1, 7, 42): spoken((1, 9), (5, 12), (10, 15)),
    (1, 9, 37): spoken((1, 14), (14, 31)),
    (1, 9, 50): spoken((1, 14), (14, 16)),
    (1, 9, 92): spoken((1, 14), (14, 23)),
    (1, 9, 118): spoken((1, 15), (15, 31)),
    (1, 28, 9): spoken((1, 15), (10, 18)),
    (1, 55, 48): spoken((1, 2)),  # one long word, which Quran.com took for two
    (2, 10, 49): spoken((1, 22)),  # the clip runs on into "qul" of 10:50
    (4, 5, 2): spoken((1, 14), (13, 52)),
    (4, 18, 16): spoken((1, 14), (7, 19)),
    (5, 5, 60): spoken((1, 12), (10, 27)),
    (5, 16, 35): spoken((1, 13), (13, 32)),
    (5, 49, 2): spoken((1, 12), (10, 22)),
    (7, 4, 4): spoken((1, 12), (12, 14)),
    (7, 4, 19): spoken((1, 17), (17, 32), (30, 34)),
    (7, 5, 2): spoken((1, 22), (19, 52)),
    (7, 7, 9): spoken((1, 7), (6, 11)),
    (7, 12, 26): spoken((1, 16), (16, 19)),
    (7, 22, 55): spoken((1, 16)),  # held words; Quran.com made repeats of them, and in 74:52
    (7, 34, 14): spoken((1, 22), (18, 27)),
    (7, 44, 22): spoken((1, 6), (1, 6)),
    (7, 74, 52): spoken((1, 9)),
}


def audit_bundled_db(database_path=ROOT / "data/quran.db"):
    db = sqlite3.connect(database_path)
    counts = {
        (s, a): n for s, a, n in db.execute(
            "SELECT surah_id,ayah_number,COUNT(*) FROM words GROUP BY 1,2"
        )
    }
    bad = []
    timings = {}
    for rid, s, a, raw in db.execute(
        "SELECT reciter_id,surah_id,ayah_number,segments FROM timings"
    ):
        segs = json.loads(raw)
        timings[(rid, s, a)] = segs
        starts = [x[1] for x in segs]
        if (
            not segs
            or {x[0] for x in segs} != set(range(1, counts[(s, a)] + 1))
            or starts != sorted(set(starts))
            or any(segs[i][2] > segs[i + 1][1] for i in range(len(segs) - 1))
            or any(
            len(x) != 3 or x[1] < 0
            or not 1 <= x[0] <= counts[(s, a)] or x[2] <= x[1]
            for x in segs
            )
        ):
            bad.append((rid, s, a))
    provenance = dict(db.execute("SELECT key,value FROM data_provenance"))
    provider_ok = True
    if provenance.get("quran_com_content", "").startswith("excluded"):
        provider_values = db.execute(
            """
            SELECT
              SUM(length(translation_en)), SUM(length(transliteration)),
              SUM(length(qcf_v2)), SUM(qcf_page), SUM(qcf_line),
              SUM(CASE WHEN qcf_span_end <> position THEN 1 ELSE 0 END)
            FROM words
            """
        ).fetchone()
        ayah_pages = db.execute("SELECT SUM(page) FROM ayahs").fetchone()[0]
        provider_ok = provider_values == (0, 0, 0, 0, 0, 0) and ayah_pages == 0
    legacy = provenance.get("timings", "").startswith("QDC-derived repeat timings over")
    exact = True
    # Legacy source goldens remain available for the private v65 baseline audit.
    # The release asset has no Quran.com rows; what it ships and the exact
    # corpora that left are hash-bound in the delivery delta gate.
    if legacy:
        row = db.execute(
            "SELECT segments FROM timings WHERE reciter_id=1 "
            "AND surah_id=2 AND ayah_number=214"
        ).fetchone()
        starts = {x[0]: x[1] for x in json.loads(row[0])}
        exact &= [starts[p] for p in (25, 26, 27, 28)] == [
            24_940, 27_160, 29_190, 30_270
        ]
        row = db.execute(
            "SELECT segments FROM timings WHERE reciter_id=1 "
            "AND surah_id=5 AND ayah_number=52"
        ).fetchone()
        starts = {x[0]: x[1] for x in json.loads(row[0])}
        exact &= [starts[p] for p in (11, 12)] == [14_360, 15_600]
        repaired = {}
        for s, a in ((2, 229), (2, 235), (4, 19), (5, 66), (6, 145)):
            row = db.execute(
                "SELECT segments FROM timings WHERE reciter_id=1 "
                "AND surah_id=? AND ayah_number=?",
                (s, a),
            ).fetchone()
            repaired[(s, a)] = json.loads(row[0])
        exact &= order(repaired[(2, 229)]) == list(range(1, 47))
        exact &= [s for s in repaired[(2, 229)] if s[0] in (16, 17)] == [
            [16, 20_310, 21_140], [17, 22_715, 23_740]
        ]
        exact &= order(repaired[(2, 235)]) == list(range(1, 48))
        exact &= [s for s in repaired[(2, 235)] if s[0] in (22, 23)] == [
            [22, 23_230, 24_001], [23, 26_235, 27_010]
        ]
        exact &= [s for s in repaired[(5, 66)] if s[0] == 13] == [
            [13, 14_791, 15_870]
        ]
        exact &= not any(
            order(repaired[(4, 19)])[i : i + 4] == [17, 18, 17, 18]
            for i in range(len(repaired[(4, 19)]) - 3)
        )
        exact &= order(repaired[(6, 145)]) == list(range(1, 40))
        exact &= timings[(1, 2, 253)][:8] == [
            [1, 1_179, 1_650],
            [2, 1_650, 2_370],
            [3, 2_370, 3_500],
            [4, 3_500, 4_400],
            [5, 4_400, 4_970],
            [6, 4_970, 5_970],
            [7, 5_970, 6_710],
            [8, 6_710, 7_540],
        ]
        # The onset (1951 ms) still clamps word 1 alone and does not translate the
        # row (#626). Words 2-3 moved +100 ms in quran-v54 when the database was
        # rebuilt from its own pipeline: an evidenced boundary improvement, not an
        # onset delay — mean |start residual| falls 331 ms -> 248 ms against both
        # forced aligners (tools/timing_verdicts/v54-pipeline-resync.json).
        exact &= timings[(7, 4, 148)][:3] == [
            [1, 1_951, 4_790],
            [2, 4_790, 5_510],
            [3, 5_510, 6_390],
        ]
        exact &= {
            key: timings[key][0][1]
            for key in ((4, 3, 113), (4, 4, 88), (7, 5, 109))
        } == {
            (4, 3, 113): 6_009,
            (4, 4, 88): 5_968,
            (7, 5, 109): 6_636,
        }
        # This is the phrase from Hani 5:2 that regressed to one long held word in
        # quran-v54. Pin both passes so a one-pass fallback can never ship again.
        exact &= [segment for segment in timings[(7, 5, 2)] if 19 <= segment[0] <= 23] == [
            [19, 19_670, 20_970],
            [20, 20_970, 21_600],
            [21, 21_600, 22_100],
            [22, 22_100, 23_570],
            [19, 23_590, 25_300],
            [20, 25_300, 25_980],
            [21, 25_980, 26_620],
            [22, 26_620, 27_890],
            [23, 27_890, 29_810],
        ]
    exact &= dict(db.execute("SELECT key,value FROM data_provenance")) == {
        "quran_com_content": "excluded from committed database; runtime cache only",
        "timings": (
            "QDC-derived repeat timings over everyayah recordings; bundled app-release dataset"
            if legacy else
            "our own alignments of the recordings streamed (tools/reciter_align); "
            "Yasser Al-Dosari from Qur'anic Universal Audio v3"
        ),
        "qdc_delivery": "bundled; updated through app releases" if legacy else DELIVERY,
    }
    # Every verse of every voice ships. (The v65 baseline withheld five its sources could not
    # describe safely, and Quran.com's own data left them out until quran-v80.)
    if not legacy:
        exact &= all(
            set(counts) == {(s, a) for rid_, s, a in timings if rid_ == rid} for rid, *_ in RECITERS
        )
        # Restarts that sources, repairs or an earlier rule of ours have lost before.
        for key, expected in REPEAT_ORDERS.items():
            exact &= order(timings[key]) == expected
    for path in AUDIO_ONSETS_DIR.glob("*.json"):
        payload = json.loads(path.read_text(encoding="utf-8"))
        # A range-sliced reciter has no audio to scan: its ceilings are the cut lengths in the
        # verse index, so there is no detector to pin (the durations are still checked below).
        derived = "source" in payload["detector"]
        exact &= derived or payload["detector"] == onset_detector.detector_metadata(payload["offsets"])
        # Every scanned ayah carries the duration ceiling the build gates on,
        # and no shipped row spans more time than its own recording holds.
        exact &= len(payload["durations"]) == payload["scannedAyahs"]
        for verse, length in payload["durations"].items():
            s, a = map(int, verse.split(":"))
            row = timings.get((payload["reciterId"], s, a))
            exact &= row is None or (
                row[-1][2] <= length
                and row[-1][2] - row[0][1] <= length
            )
        rid = payload["reciterId"]
        for verse, onset in payload["offsets"].items():
            s, a = map(int, verse.split(":"))
            row = timings.get((rid, s, a))
            if row is None:
                continue
            exact &= row[0][1] >= onset
            exact &= db.execute(
                "SELECT audio_onset_ms FROM timings "
                "WHERE reciter_id=? AND surah_id=? AND ayah_number=?",
                (rid, s, a),
            ).fetchone() == (onset,)
    # Upstream WBW glosses sometimes ship a trailing space ("those "); English
    # only joins words with a space, so untrimmed glosses read as a double gap.
    untrimmed = db.execute(
        "SELECT COUNT(*) FROM words "
        "WHERE translation_en != trim(translation_en) "
        "OR transliteration != trim(transliteration)"
    ).fetchone()[0]
    exact &= untrimmed == 0
    # 4:152 — the public DB strips provider glosses; parity builds still pin
    # the historical trailing-space regression to its normalized value.
    exact &= db.execute(
        "SELECT translation_en FROM words "
        "WHERE surah_id=4 AND ayah_number=152 AND position=10"
    ).fetchone() == (
        "" if provenance.get("quran_com_content", "").startswith("excluded") else "those",
    )
    overrides = list((TOOLS / "timing_overrides").glob("*.json"))
    return not bad and exact and provider_ok and not overrides and db.execute(
        "PRAGMA integrity_check"
    ).fetchone()[0] == "ok"


def check_reciter_catalog():
    """The packaged catalog matches declarations and derives timing support."""
    with sqlite3.connect(ROOT / "data/quran.db") as db:
        actual = list(db.execute(
            "SELECT id,slug,name,style,has_timings FROM reciters ORDER BY id"
        ))
        timing_rows = list(db.execute(
            "SELECT reciter_id,surah_id,ayah_number,segments FROM timings"
        ))
    return (
        actual == declared_reciter_rows(timing_rows)
        and len(actual) == len(RECITERS)
        and all(row[4] == 1 for row in actual)
    )


def check_gloss_normalize():
    """load_wbw runs glosses through normalize_text — lock the 4:152 shape."""
    return (
        normalize_text("those ") == "those"
        and normalize_text(" those") == "those"
        and normalize_text("those\u00a0") == "those"
        and normalize_text("soon") == "soon"
    )


def check_official_spelling():
    """The words, chapter names and lemmas are spelled so their faces can draw them."""
    with sqlite3.connect(ROOT / "data/quran.db") as con:
        shipped = [t for query in ("select arabic from words", "select text_uthmani from ayahs")
                   for (t,) in con.execute(query)]
        names = dict(con.execute("select id, name_arabic from surahs"))
        lemmas = {t for (t,) in con.execute("select lemma from word_morphology")}
    return (
        official_spelling("فَٱدَّـٰرَ") == "فَٱدَّٰرَ"
        and official_spelling("جَنَّـٰتٖ") == "جَنَّٰتٖ"
        and official_spelling("مَجۡر\u065cىٰهَا") == "مَجۡر\u06eaىٰهَا"
        # The seat of a floating hamza is the Complex's own spelling.
        and official_spelling("يَسۡـَٔلُونَ") == "يَسۡـَٔلُونَ"
        and all(official_spelling(text) == text for text in shipped)
        and [names[s] for s in (14, 76, 82, 84)] == ["إبراهيم", "الإنسان", "الانفطار", "الانشقاق"]
        # QAC writes a hamza above as '#'; it once decoded to a small yeh.
        and buckwalter_to_arabic("maso_#uwl") == "مَسْـ\u0654ُول"
        and "مَسْـ\u0654ُول" in lemmas
        and not any("\u0640\u06e6" in lemma for lemma in lemmas)
    )


def check_word_2_72():
    """2:72's fourth word is one word, as printed, and times made while it was two follow it there."""
    with sqlite3.connect(ROOT / "data/quran.db") as con:
        words = [w for (w,) in con.execute(
            "select arabic from words where surah_id=2 and ayah_number=72 order by position")]
        (verse,) = con.execute("select text_uthmani from ayahs where surah_id=2 and ayah_number=72").fetchone()
        rows = [[p for p, _s, _e in json.loads(r)] for (r,) in con.execute(
            "select segments from timings where surah_id=2 and ayah_number=72")]
    old = [[p, p * 10, p * 10 + 10] for p in (1, 2, 3, 4, 5, 3, 4, 5, 6, 7, 8, 9, 10, 11)]
    new = one_word_2_72((2, 72), old, WORDS_IN_2_72)
    return (
        len(words) == WORDS_IN_2_72 and verse.split() == words
        and words[3] == "\u0641\u064e\u0671\u062f\u0651\u064e\u0670\u0631\u064e\u0670\u0621\u06e1\u062a\u064f\u0645\u06e1"
        and all(set(row) == set(range(1, WORDS_IN_2_72 + 1)) for row in rows)
        # Both passes join; every other span keeps its times.
        and [s[0] for s in new] == [1, 2, 3, 4, 3, 4, 5, 6, 7, 8, 9, 10]
        and new[3] == new[5] == [4, 40, 60] and new[-1] == [10, 110, 120]
        and one_word_2_72((2, 72), new, WORDS_IN_2_72) == new
        # Private views for older versions keep its 11 words; no other verse is touched.
        and one_word_2_72((2, 72), old, 11) == old
        and one_word_2_72((2, 71), old, 11) == old
    )


def check_morphology_words():
    """Every word carries its own root and lemma, also where the corpus counts words differently.

    Matching the two by number alone gave every word after the difference its neighbour's:
    the hoopoe of 27:20 opened "see"."""
    with sqlite3.connect(ROOT / "data/quran.db") as con:
        missing = con.execute(
            "select count(*) from words left join word_morphology m using(surah_id,ayah_number,position) "
            "where m.lemma is null").fetchone()[0]
        lemma = {(s, a, p): unicodedata.normalize("NFC", text) for s, a, p, text in con.execute(
            "select surah_id,ayah_number,position,lemma from word_morphology")}
    expected = {
        (2, 72, 5): "فِى", (2, 72, 6): "ٱللَّه",
        (2, 181, 3): "بَعْد", (2, 181, 4): "مَا", (2, 181, 5): "سَمِعَ",
        (8, 6, 4): "بَعْد", (8, 6, 6): "تَبَيَّنَ",
        (13, 37, 8): "بَعْد", (13, 37, 10): "جَآءَ",
        (15, 7, 1): "لَو", (15, 7, 2): "أَتَى",
        (27, 20, 4): "مَا", (27, 20, 7): "هُدْهُد",
        (36, 22, 1): "مَا", (36, 22, 3): "عَبَدَ",
        (37, 130, 3): "إِلْيَاس", (37, 130, 4): "إِلْيَاس",
        (37, 164, 1): "مَا", (37, 164, 2): "إِلَّا",
        (41, 47, 25): "مَا", (41, 47, 27): "شَهِيد",
    }
    try:
        on_our_words({1: [], 2: []}, 3, None)
        return False
    except SystemExit:
        pass
    return missing == 0 and all(lemma[key] == unicodedata.normalize("NFC", want) for key, want in expected.items())


def check_qcf_v2_page_runs():
    """The public DB must not retain any Quran.com QCF glyph or layout value.

    Font QCF2{page} maps U+FC41 onward, one codepoint per glyph, to that page's
    words in reading order. A word labelled with a page whose font does not
    address it there is drawn by the wrong font: page 570 once carried 70:40
    with page 569's codepoints and rendered it as tofu with a gold ayah circle
    in the middle of the line. The check is the whole defect class, so it runs
    over all 604 pages rather than the one that was reported."""
    db = sqlite3.connect(ROOT / "data/quran.db")
    retained = db.execute(
        "SELECT COUNT(*) FROM words WHERE qcf_v2 <> '' OR qcf_page <> 0 OR qcf_line <> 0"
    ).fetchone()[0]
    db.close()
    return retained == 0


def check_qcf_v2_run_assertion():
    """assert_qcf_v2_runs must reject the shapes that shipped broken.

    Two of them: page 2 wearing one of page 1's codepoints -- the exact
    off-by-one-page defect, in miniature -- and a layout that came back empty,
    which a run check alone would call perfect."""
    first = QCF_V2_FIRST_CODEPOINT

    def book(pages):
        return {
            (1, page): [("w", chr(first + i), page, 1) for i in codes]
            for page, codes in pages.items()
        }

    good = book({page: (0, 1) for page in range(1, 605)})
    assert_qcf_v2_runs(good)

    checks = []
    broken = book({page: (0, 1) for page in range(1, 605)})
    broken[(1, 2)] = [("w", chr(first + 2), 2, 1), ("w", chr(first), 2, 1)]
    try:
        assert_qcf_v2_runs(broken)
        checks.append(False)
    except SystemExit as e:
        checks.append("page 2" in str(e))

    short = book({page: (0, 1) for page in range(1, 604)})
    try:
        assert_qcf_v2_runs(short)
        checks.append(False)
    except SystemExit as e:
        checks.append("no glyphs at all" in str(e))

    try:
        assert_qcf_v2_runs({})
        checks.append(False)
    except SystemExit as e:
        checks.append("no glyphs at all" in str(e))

    return all(checks)


def check_audit_holds():
    """A hold may only restore a row the baseline ships, never invent one."""
    from build_db import AUDIT_HOLDS_FILE

    # 1. Every committed hold must match its shipped baseline byte for byte.
    #    That is what keeps a hold out of the timing delta entirely: it cannot
    #    smuggle a new payload past the dual-model gate.
    parity = True
    if AUDIT_HOLDS_FILE.is_file():
        payload = json.loads(AUDIT_HOLDS_FILE.read_text(encoding="utf-8"))
        base = subprocess.run(
            ["git", "merge-base", "HEAD", "origin/master"],
            cwd=ROOT, text=True, capture_output=True, check=True,
        ).stdout.strip()
        # Public assets no longer hold the Quran.com corpora. Keep checking legacy holds
        # against the exact ones that left, never an arbitrary older row.
        manifest = json.loads((ROOT / "data/qf-timing-transition.json").read_text())
        retired = retired_rows(read_git_timing_rows(manifest["baselineCommit"]), manifest)
        if not retired:
            return False
        baseline = {key: row for key, row in read_git_timing_rows(base).items() if key[0] not in QF_TIMING_SLUGS}
        baseline.update(retired)
        for row in payload.get("rows") or []:
            key = (row["reciterSlug"], row["surahId"], row["ayah"])
            shipped = baseline.get(key)
            if row.get("segments") is None:
                # Keeps withheld a row the baseline does not ship either; it
                # restores nothing, so there is no payload to compare.
                if shipped is not None or not row.get("reason") or not row.get("models"):
                    parity = False
                    break
                continue
            if shipped is None:
                parity = False
                break
            if (row["segments"] != shipped["segments"]
                    or row["audioOnsetMs"] != shipped["audioOnsetMs"]):
                parity = False
                break
            if not row.get("reason") or not row.get("models"):
                parity = False
                break

    # 2. The mechanism restores a changed row and re-adds a dropped one.
    with tempfile.TemporaryDirectory() as tmp:
        holds = Path(tmp) / "audit-held-rows.json"
        holds.write_text(json.dumps({"rows": [
            {"reciterId": 1, "reciterSlug": "Alafasy_128kbps", "surahId": 1,
             "ayah": 1, "reason": "test", "audioOnsetMs": 7,
             "segments": [[1, 0, 100]]},
            {"reciterId": 2, "reciterSlug": "Husary_64kbps", "surahId": 1,
             "ayah": 2, "reason": "test", "audioOnsetMs": 0,
             "segments": [[1, 0, 50]]},
            {"reciterId": 5, "reciterSlug": "Abdurrahmaan_As-Sudais_192kbps",
             "surahId": 1, "ayah": 4, "reason": "test", "audioOnsetMs": None,
             "segments": None},
        ]}))
        rows = [
            (1, 1, 1, json.dumps([[1, 0, 999]])),
            (3, 1, 3, json.dumps([[1, 0, 5]])),
            (5, 1, 4, json.dumps([[1, 0, 70]])),
        ]
        out, onsets, held = apply_audit_holds(rows, {(1, 1, 1): 0}, holds)
        restored = dict(((r, s, a), segs) for r, s, a, segs in out)
        mechanism = (
            held == 3
            and (5, 1, 4) not in restored                         # stays withheld
            and json.loads(restored[(1, 1, 1)]) == [[1, 0, 100]]
            and onsets[(1, 1, 1)] == 7
            and json.loads(restored[(2, 1, 2)]) == [[1, 0, 50]]   # dropped row re-added
            and json.loads(restored[(3, 1, 3)]) == [[1, 0, 5]]    # untouched
        )
    return parity and mechanism


def check_recovered_boundary_repairs():
    """A missing row defers only its boundary repair until coverage recovers."""
    edits = {
        "edits": [
            {
                "reciterId": 1,
                "surahId": 1,
                "ayah": 1,
                "kind": "boundary",
                "segments": [[1, 0, 40], [2, 40, 100]],
            },
            {
                "reciterId": 1,
                "surahId": 1,
                "ayah": 2,
                "kind": "boundary",
                "segments": [[1, 0, 40], [2, 40, 100]],
            },
        ]
    }
    source = json.dumps([[1, 0, 50], [2, 50, 100]], separators=(",", ":"))
    with tempfile.TemporaryDirectory() as directory:
        repairs = Path(directory)
        (repairs / "fixture.json").write_text(json.dumps(edits), encoding="utf-8")
        with patch("build_db.REPAIRS_DIR", repairs):
            # A boundary repair cannot supply coverage for a missing row or a
            # row that is present but lacks the repaired position.
            deferred = apply_timing_repairs(
                [(1, 1, 2, source)],
                {(1, 1): 2, (1, 2): 2},
                skip_missing_boundary_keys={(1, 1, 1)},
            )
            deferred_incomplete = apply_timing_repairs(
                [(1, 1, 1, json.dumps([[1, 0, 100]]))],
                {(1, 1): 2, (1, 2): 2},
                skip_missing_boundary_keys={(1, 1, 1), (1, 1, 2)},
            )
            # After fallback coverage, replay only the deferred row's boundary.
            replayed = apply_timing_repairs(
                [(1, 1, 1, source), (1, 1, 2, source)],
                {(1, 1): 2, (1, 2): 2},
                only_keys={(1, 1, 1)},
                only_kinds={"boundary"},
            )
    return (
        json.loads(deferred[0][3]) == [[1, 0, 40], [2, 40, 100]]
        and json.loads(deferred_incomplete[0][3]) == [[1, 0, 100]]
        and json.loads(replayed[0][3]) == [[1, 0, 40], [2, 40, 100]]
        and replayed[1][3] == source
    )


def check_timing_delta():
    """Fail closed unless every shipped timing delta has current evidence."""
    try:
        with sqlite3.connect(ROOT / "data" / "quran.db") as current:
            provenance = dict(current.execute("SELECT key,value FROM data_provenance"))
        if provenance.get("qdc_delivery") == "quran-align-only audit build":
            return True, "QDC corpus intentionally excluded; quran-align fallback audited separately"
        base = subprocess.run(
            ["git", "merge-base", "HEAD", "origin/master"],
            cwd=ROOT,
            text=True,
            capture_output=True,
            check=True,
        ).stdout.strip()
        before = read_git_timing_rows(base)
        after = read_timing_rows(ROOT / "data" / "quran.db")
        if provenance.get("qdc_delivery") != DELIVERY:
            raise ValueError("the bundled database does not say where its timings are from")
        manifest = json.loads((ROOT / "data/qf-timing-transition.json").read_text())
        before = verify_asset_transition(before, after, manifest)
        # 2:72's word 4 was once stored as two. Put a baseline from then on today's numbering, so
        # the gate still compares every time in it with what ships.
        for key, row in before.items():
            if key[1:] == (2, 72):
                segments = one_word_2_72(key[1:], row["segments"], WORDS_IN_2_72)
                payload = make_payload(segments, row["audioOnsetMs"])
                before[key] = {**payload, "payloadHash": payload_hash(payload),
                               "topologyHash": topology_hash(segments)}
        ledger = {}
        for path in sorted(VERDICTS_DIR.glob("*.json")):
            if path.name == "qf-source-transition.json":
                # This ledger gates the private runtime view, never bundled data.
                continue
            entries = load_verdict_ledger(path)
            duplicate = set(ledger) & set(entries)
            if duplicate:
                raise ValueError(f"duplicate timing verdict(s): {sorted(duplicate)}")
            ledger.update(entries)
        report = build_delta(
            before, after, ledger
        )
        bootstraps = [
            entry
            for path in sorted(TIMING_SOURCES_DIR.glob("*-corpora.json"))
            for entry in load_corpus_bootstraps(path)
        ]
        rejected = rejected_changes(report["changes"], bootstraps)
    except (OSError, subprocess.CalledProcessError, ValueError, sqlite3.Error) as exc:
        return False, str(exc)
    if rejected:
        return False, "; ".join(f"{change['key']}: {reason}" for change, reason in rejected)
    return True, f"{report['summary']['changedRows']} accepted timing DB delta(s)"


def check_alignment_payload_parse():
    rows = [{"surah": 1, "ayah": 1, "segments": [[0, 1, 2, 3]]}]
    encoded = json.dumps(rows)
    valid = (
        parse_alignment_payload(encoded) == rows
        and parse_alignment_payload(f"Crashed Command ['align']\n{encoded}") == rows
    )
    try:
        parse_alignment_payload(f"unrecognized diagnostic\n{encoded}")
        return False
    except json.JSONDecodeError:
        return valid


def check_qua_clip_occurrences():
    """A streamed clip keeps every source occurrence inside its real clock."""
    source_rows = [
        ["2:1", 100, 400, False, 0, [[1, 110, 150], [2, 160, 200]]],
        [
            "2:1", 500, 800, True, 0,
            [[1, 510, 550], [2, 560, 600], [3, 610, 700]],
        ],
        ["2:1", 900, 1000, False, 0, [[1, 910, 990]]],
    ]
    selected = qua_clip_segments(source_rows, 100, 700, (2, 1), 3, {})
    incomplete = qua_clip_segments(source_rows[:1], 100, 700, (2, 1), 3, {})
    return selected == [
        [1, 10, 50], [2, 60, 100],
        [1, 410, 450], [2, 460, 500], [3, 510, 600],
    ] and incomplete is None


def check_source_locked_reciter_completion():
    """A full build replaces every own-aligned voice whole; the audit build touches none."""
    word_counts = {(1, 1): 4, (32, 24): 10}
    aligned = {key: [[1, 5, 100]] for key in word_counts}
    kept = (99, 1, 1, "another voice")
    timing_rows = [kept, (YASSER_RECITER_ID, 1, 1, "stale"), *((rid, 1, 1, "stale") for rid in CLIP_ALIGNED_RECITERS)]
    with (
        patch("build_db.fetch", return_value=Path("unused")),
        patch("build_db.verify_source"),
        patch("build_db.load_qua_timings", return_value=aligned),
        patch("build_db.load_range_timings", return_value=aligned),
        patch("build_db.load_clip_alignment_timings", return_value=aligned),
    ):
        audit = append_new_reciter_timings(timing_rows, word_counts, {}, {}, include_yasser_qua=False)
        full = append_new_reciter_timings(timing_rows, word_counts, {}, {})
        # The private build for older app versions has Quran.com's rows for some, and keeps them.
        private = append_new_reciter_timings(timing_rows, word_counts, {}, {}, own_ids=(6,))
    rebuilt = {rid: {row[1:3] for row in full if row[0] == rid} for rid in (YASSER_RECITER_ID, *OWN_ALIGNMENT_IDS)}
    return (audit == timing_rows and (1, 1, 1, "stale") in private and (6, 1, 1, "stale") not in private
            and kept in full and not any(row[3] == "stale" for row in full)
            and all(keys == set(word_counts) for keys in rebuilt.values()))


def check_clip_voices_are_their_artifacts():
    """What ships for a voice we aligned is that alignment, word for word: no other source's times
    (Quran.com's may not be bundled) and no hand edit can stand in the asset unnoticed."""
    with sqlite3.connect(ROOT / "data/quran.db") as db:
        counts = {(s, a): n for s, a, n in db.execute(
            "SELECT surah_id,ayah_number,COUNT(*) FROM words GROUP BY 1,2")}
        for rid in CLIP_ALIGNED_RECITERS:
            rows = load_clip_alignment_timings(rid, counts)
            shipped = {(s, a): json.loads(raw) for s, a, raw in db.execute(
                "SELECT surah_id,ayah_number,segments FROM timings WHERE reciter_id=?", (rid,))}
            if set(rows) != set(shipped):
                return False
            for key, segs in rows.items():
                # The build only moves a first start up to the file's voice and a last end into the file.
                if ([s[0] for s in segs] != [s[0] for s in shipped[key]]
                        or [s[1] for s in segs[1:]] != [s[1] for s in shipped[key][1:]]
                        or shipped[key][0][1] < segs[0][1]):
                    return False
    return True


def check_replaced_corpora_name_their_artifact():
    """A re-timed voice's approval is for the alignment file committed beside it."""
    entries = [
        entry["evidence"]
        for path in sorted(TIMING_SOURCES_DIR.glob("*-corpora.json"))
        for entry in load_corpus_bootstraps(path)
        if entry["evidence"]["kind"] == "pinned_corpus_replacement"
    ]
    return bool(entries) and all(
        hashlib.sha256((ROOT / entry["artifact"]).read_bytes()).hexdigest() == entry["artifactSha256"]
        for entry in entries
    )


def main():
    cases = load_cases()
    failures = []
    for case in cases:
        label = case.get("label") or case.get("id") or case["_path"]
        stem = Path(case["_path"]).stem
        if case.get("id") and case["id"] != stem:
            failures.append(
                (label, f"id {case['id']!r} must match filename stem {stem!r}", None)
            )
            print(f"  FAIL {label} (id/filename mismatch)")
            continue
        pipeline = case.get("pipeline") or "clean_qdc_artifacts"
        try:
            segs = resolve_input(case)
            if pipeline == "erases_span_repeat":
                ok, detail = run_pipeline(case, segs)
                got_order = None
            else:
                got = run_pipeline(case, segs)
                ok, detail = check_expected(case, got)
                got_order = order(got) if got is not None else None
        except SystemExit as e:
            failures.append((label, str(e), None))
            print(f"  FAIL {label}: {e}")
            continue
        if not ok:
            failures.append((label, detail, got_order))
        print(f"  {'ok  ' if ok else 'FAIL'} {label}")
        if case.get("input_positions") is not None:
            print(f"        in={case['input_positions']}")
        if pipeline in {
            "boundary_repair",
            "erases_span_repeat",
            "false_same_position_lead",
            "preserve_peer_repeats",
            "rebase_timing_repair",
        }:
            print(
                f"        repair={case.get('repair_positions') or case.get('repair_segments')}"
            )
            if pipeline == "erases_span_repeat":
                print(f"        erases={case.get('expected_erases')}")
        elif got_order is not None:
            print(f"        out={got_order}")
        if not ok and detail:
            for line in detail.splitlines():
                print(f"        {line}")
    confidence_ok = check_confidence()
    audio_onset_ok = check_audio_onset_pipeline()
    completion_ok = check_completion_pipeline()
    gloss_ok = check_gloss_normalize()
    spelling_ok = check_official_spelling()
    word_2_72_ok = check_word_2_72()
    morphology_ok = check_morphology_words()
    alignment_payload_ok = check_alignment_payload_parse()
    qua_clip_ok = check_qua_clip_occurrences()
    source_locked_ok = check_source_locked_reciter_completion()
    replaced_ok = check_replaced_corpora_name_their_artifact()
    clip_voices_ok = check_clip_voices_are_their_artifacts()
    database_ok = audit_bundled_db()
    reciter_catalog_ok = check_reciter_catalog()
    qcf_runs_ok = check_qcf_v2_page_runs()
    qcf_assert_ok = check_qcf_v2_run_assertion()
    recovered_boundary_ok = check_recovered_boundary_repairs()
    audit_holds_ok = check_audit_holds()
    timing_delta_ok, timing_delta_detail = check_timing_delta()
    print(f"  {'ok  ' if confidence_ok else 'FAIL'} weighted 2:214 confidence checks")
    print(f"  {'ok  ' if audio_onset_ok else 'FAIL'} audio evidence and onset checks")
    print(f"  {'ok  ' if completion_ok else 'FAIL'} complete fallback and physics checks")
    print(f"  {'ok  ' if gloss_ok else 'FAIL'} WBW gloss whitespace normalize")
    print(f"  {'ok  ' if spelling_ok else 'FAIL'} words, chapter names and lemmas in the official spelling")
    print(f"  {'ok  ' if word_2_72_ok else 'FAIL'} 2:72 holds its fourth word as one")
    print(f"  {'ok  ' if morphology_ok else 'FAIL'} every word has its own root and lemma")
    print(
        f"  {'ok  ' if alignment_payload_ok else 'FAIL'} "
        "quran-align release payload parse"
    )
    print(f"  {'ok  ' if qua_clip_ok else 'FAIL'} QUA clip occurrence selection")
    print(
        f"  {'ok  ' if source_locked_ok else 'FAIL'} "
        "source-locked reciter completion"
    )
    print(f"  {'ok  ' if replaced_ok else 'FAIL'} re-timed voices name their alignment file")
    print(f"  {'ok  ' if clip_voices_ok else 'FAIL'} every aligned voice ships exactly as its alignment file says")
    print(f"  {'ok  ' if database_ok else 'FAIL'} bundled timing database invariants")
    print(f"  {'ok  ' if reciter_catalog_ok else 'FAIL'} declared reciter catalog")
    print(f"  {'ok  ' if qcf_runs_ok else 'FAIL'} public DB excludes QCF V2 fields")
    print(f"  {'ok  ' if qcf_assert_ok else 'FAIL'} QCF V2 run assertion rejects a wrong page")
    print(f"  {'ok  ' if recovered_boundary_ok else 'FAIL'} recovered-row boundary deferral")
    print(f"  {'ok  ' if audit_holds_ok else 'FAIL'} audit holds restore only baseline rows")
    print(f"  {'ok  ' if timing_delta_ok else 'FAIL'} fail-closed timing DB delta gate")
    if not confidence_ok:
        failures.append(("weighted confidence", "2:214 checks failed", None))
    if not audio_onset_ok:
        failures.append(("audio onsets", "evidence/onset checks failed", None))
    if not completion_ok:
        failures.append(("timing finalizer", "completion/fallback checks failed", None))
    if not gloss_ok:
        failures.append(("gloss normalize", "trailing-space strip failed", None))
    if not spelling_ok:
        failures.append(("Arabic spelling", "a shipped word departs from the official text", None))
    if not word_2_72_ok:
        failures.append(("2:72", "its fourth word or its times are split", None))
    if not morphology_ok:
        failures.append(("morphology", "a word has a neighbour's root or lemma", None))
    if not alignment_payload_ok:
        failures.append(("quran-align payload", "release artifact parse failed", None))
    if not qua_clip_ok:
        failures.append(("QUA clip occurrences", "clip clock selection failed", None))
    if not source_locked_ok:
        failures.append(("source-locked reciters", "partial corpus was not completed", None))
    if not replaced_ok:
        failures.append(("re-timed voices", "an approval is for another alignment file", None))
    if not clip_voices_ok:
        failures.append(("aligned voices", "a shipped row is not the alignment's", None))
    if not database_ok:
        failures.append(("bundled database", "timing audit failed", None))
    if not reciter_catalog_ok:
        failures.append(("reciter catalog", "database does not match declarations", None))
    if not qcf_runs_ok:
        failures.append(("public QCF exclusion", "Quran.com QCF data remains in quran.db", None))
    if not qcf_assert_ok:
        failures.append(("QCF V2 run assertion", "a wrong page number was not rejected", None))
    if not recovered_boundary_ok:
        failures.append(("recovered-row boundary deferral", "repair ordering failed", None))
    if not audit_holds_ok:
        failures.append(("audit holds", "a hold does not match the baseline row", None))
    if not timing_delta_ok:
        failures.append(("timing DB delta gate", timing_delta_detail, None))
    print()
    if failures:
        print(f"{len(failures)} FAILURE(S):")
        for label, detail, _got in failures:
            print(f"  {label}")
            if detail:
                for line in str(detail).splitlines():
                    print(f"    {line}")
        return 1
    print(f"all {len(cases) + 15} cases pass ({CASES_DIR.relative_to(Path.cwd())})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
