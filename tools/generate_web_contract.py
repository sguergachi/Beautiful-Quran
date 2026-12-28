#!/usr/bin/env python3
"""Phase-0 settings/model contract between Android (Kotlin) and web (TS).

Parses the Kotlin `Settings` data class + `data/model/Models.kt` and the
web `Settings` interface + `models.ts`, then classifies every field/type as
shared, platform-only, or renamed. Platform-only entries must be listed
below explicitly — unclassified drift fails `--check`, so a new field on
either side forces a deliberate entry instead of a silent divergence.

Usage:
  python3 tools/generate_web_contract.py           # rewrite contract.json
  python3 tools/generate_web_contract.py --check   # fail on drift/staleness
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "web/src/data/contract.json"

# Deliberate platform-only fields. Anything not shared and not listed here fails.
ANDROID_ONLY_SETTINGS = {
    "mushafBannerStyle", "highFrameRateInk", "smoothInkClock",
    "aiEnglishAlignmentEnabled", "bookTypeface", "scrollArabicFace",
    "fpsOverlayEnabled",
}
WEB_ONLY_SETTINGS = {"pagePresentation", "playbackSpeed", "gapless5Playback", "mushafGlyphWiden"}
# Same concept, different name per platform: kotlin name -> web name.
SETTINGS_RENAMES = {"developerModeEnabled": "developerMode"}

ANDROID_ONLY_MODELS = {
    "EnglishAlignmentRecord", "BookmarkedAyah", "LexiconEntry",
    "DictionarySenseGroup", "DictionaryEntry",
}
WEB_ONLY_MODELS = {"RunsOnInto", "ActiveWord"}


def kotlin_settings() -> list[str]:
    text = (ROOT / "app/src/main/java/com/beautifulquran/data/SettingsRepository.kt").read_text()
    body = re.search(r"data class Settings\((.*?)\n\)", text, re.S).group(1)
    return re.findall(r"val (\w+):", body)


def web_settings() -> list[str]:
    text = (ROOT / "web/src/data/settings.ts").read_text()
    body = re.search(r"export interface Settings \{(.*?)\n\}", text, re.S).group(1)
    return re.findall(r"^\s+(\w+):", body, re.M)


def kotlin_models() -> list[str]:
    text = (ROOT / "app/src/main/java/com/beautifulquran/data/model/Models.kt").read_text()
    return re.findall(r"data class (\w+)\(", text)


def web_models() -> list[str]:
    text = (ROOT / "web/src/data/models.ts").read_text()
    return re.findall(r"export interface (\w+)", text)


def build() -> tuple[dict, list[str]]:
    kt_s, web_s = kotlin_settings(), web_settings()
    kt_m, web_m = kotlin_models(), web_models()
    errors: list[str] = []

    web_names = {SETTINGS_RENAMES.get(f, f) for f in kt_s}
    shared_settings = sorted(web_names & set(web_s))
    for f in kt_s:
        name = SETTINGS_RENAMES.get(f, f)
        if name not in web_s and f not in ANDROID_ONLY_SETTINGS:
            errors.append(f"Kotlin Settings field {f!r} is neither in web Settings nor ANDROID_ONLY_SETTINGS/RENAMES")
    for f in web_s:
        if f not in web_names and f not in WEB_ONLY_SETTINGS:
            errors.append(f"Web Settings field {f!r} is neither shared nor WEB_ONLY_SETTINGS")
    shared_models = sorted(set(kt_m) & set(web_m))
    for name in kt_m:
        if name not in web_m and name not in ANDROID_ONLY_MODELS:
            errors.append(f"Kotlin model {name!r} is neither in web models nor ANDROID_ONLY_MODELS")
    for name in web_m:
        if name not in kt_m and name not in WEB_ONLY_MODELS:
            errors.append(f"Web model {name!r} is neither shared nor WEB_ONLY_MODELS")

    contract = {
        "generatedBy": "tools/generate_web_contract.py — do not hand-edit; run the generator",
        "settings": {
            "shared": shared_settings,
            "androidOnly": sorted(ANDROID_ONLY_SETTINGS),
            "webOnly": sorted(WEB_ONLY_SETTINGS),
            "renames": SETTINGS_RENAMES,
        },
        "models": {
            "shared": shared_models,
            "androidOnly": sorted(ANDROID_ONLY_MODELS),
            "webOnly": sorted(WEB_ONLY_MODELS),
        },
    }
    return contract, errors


def main() -> int:
    check = "--check" in sys.argv
    contract, errors = build()
    rendered = json.dumps(contract, indent=2, ensure_ascii=False) + "\n"
    if errors:
        print("contract drift (classify each entry in tools/generate_web_contract.py):", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    if check:
        current = OUT.read_text() if OUT.exists() else ""
        if current != rendered:
            print(f"{OUT.relative_to(ROOT)} is stale; run tools/generate_web_contract.py", file=sys.stderr)
            return 1
        print("contract ok:", contract["settings"]["shared"].__len__(), "shared settings,",
              len(contract["models"]["shared"]), "shared models")
        return 0
    OUT.write_text(rendered)
    print(f"wrote {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
