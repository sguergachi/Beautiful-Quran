#!/usr/bin/env python3
"""Phase-0 settings/model contract between Android (Kotlin) and web (TS).

Parses the Kotlin `Settings` data class + `data/model/Models.kt` and the
web `Settings` interface + `WEB_DEFAULTS` + `models.ts` (plus enum definitions),
then verifies:
  1. Every field/model on either side is shared, renamed, or explicitly listed
     as platform-only (and no allowlist/rename entry is stale or redundant).
  2. Shared settings match in normalized type and enum members, and the web takes
     their defaults from Kotlin rather than restating any (the values it ends up
     with are checked at runtime by web/src/data/contract.test.ts).
  3. Shared models match in fields (with explicit per-model platform-only field
     allowlists) and normalized types.

Usage:
  python3 tools/generate_web_contract.py           # rewrite contract.json
  python3 tools/generate_web_contract.py --check   # fail on drift/staleness
"""
import json
import re
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "web/src/data/contract.json"

# Deliberate platform-only fields. Anything not shared and not listed here fails;
# anything listed here that no longer exists (or became shared) also fails.
ANDROID_ONLY_SETTINGS = {
    "mushafBannerStyle", "highFrameRateInk", "smoothInkClock",
    "aiEnglishAlignmentEnabled", "bookTypeface", "scrollArabicFace",
    "fpsOverlayEnabled", "quickSettingsEnabled",
}
WEB_ONLY_SETTINGS = {"pagePresentation", "playbackSpeed", "gapless5Playback", "mushafGlyphWiden"}
# Same concept, different name per platform: kotlin name -> web name.
SETTINGS_RENAMES = {"developerModeEnabled": "developerMode"}

ANDROID_ONLY_MODELS = {
    "EnglishAlignmentRecord", "BookmarkedAyah", "LexiconEntry",
    "DictionarySenseGroup", "DictionaryEntry",
}
WEB_ONLY_MODELS = {"RunsOnInto", "ActiveWord"}

# Deliberate platform-only fields on shared models.
ANDROID_ONLY_MODEL_FIELDS: dict[str, set[str]] = {
    "Word": {"qcfV2", "qcfPage", "qcfLine", "qcfSpanEnd", "lemma"},
    # Web writes the whole book in one reading at a time (repository.riwaya).
    "SurahContent": {"englishAlignmentRecords", "aiEnglishAlignmentRecords", "riwaya"},
}
WEB_ONLY_MODEL_FIELDS: dict[str, set[str]] = {}

# Known named Kotlin default constants that expand to literal values.
KOTLIN_CONST_DEFAULTS: dict[str, Any] = {
    "DEFAULT_FAVORITE_RECITER_IDS": [1, 2, 3, 4, 5, 6, 7],
    "VERSE_GAP_AUTO": -1,
}


def strip_comments(text: str) -> str:
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//.*", "", text)
    return text


def snake_lower(name: str) -> str:
    return name.lower()


def norm_kt_type(t: str) -> str:
    t = t.strip()
    if t in ("Int", "Long", "Float", "Double"):
        return "number"
    if t == "Boolean":
        return "boolean"
    if t == "String":
        return "string"
    m = re.fullmatch(r"(?:List|Set)<(.+)>", t)
    if m:
        return f"{norm_kt_type(m.group(1))}[]"
    return t


def norm_ts_type(t: str) -> str:
    t = t.strip()
    if t in ("number", "boolean", "string"):
        return t
    if t.endswith("[]"):
        return f"{norm_ts_type(t[:-2])}[]"
    return t


def parse_kt_enum_values(text: str, enum_name: str) -> list[str] | None:
    m = re.search(rf"enum class {re.escape(enum_name)}(?:\([^)]*\))?\s*\{{([^}}]*)\}}", text, re.S)
    if not m:
        return None
    body = strip_comments(m.group(1)).split(";")[0]
    values: list[str] = []
    for line in body.split(","):
        line = line.strip()
        if not line:
            continue
        ident = re.match(r"([A-Z][A-Z0-9_]*)", line)
        if ident:
            values.append(snake_lower(ident.group(1)))
    return values


def parse_ts_union_enum(text: str, type_name: str) -> list[str] | None:
    # Single-line or multi-line string-literal union.
    m = re.search(
        rf"export type {re.escape(type_name)}\s*=\s*((?:\s*\|?\s*'[^']+')+)",
        text,
    )
    if not m:
        return None
    return re.findall(r"'([^']+)'", m.group(1))


def parse_kt_default(raw: str, kt_enums: dict[str, list[str]]) -> Any:
    s = raw.strip()
    if s in KOTLIN_CONST_DEFAULTS:
        return KOTLIN_CONST_DEFAULTS[s]
    if s in ("true", "false"):
        return s == "true"
    if s in ("emptyList()", "emptySet()"):
        return []
    m_enum = re.fullmatch(r"(\w+)\.(\w+)", s)
    if m_enum and m_enum.group(1) in kt_enums:
        return snake_lower(m_enum.group(2))
    if re.fullmatch(r"-?\d+", s):
        return int(s)
    if re.fullmatch(r"-?\d+(?:\.\d+)?[fF]?", s):
        num = float(s.rstrip("fF"))
        return int(num) if num.is_integer() else num
    if s.startswith('"') and s.endswith('"'):
        return s[1:-1]
    return s


def parse_ts_default(raw: str) -> Any:
    s = raw.strip()
    if s in ("true", "false"):
        return s == "true"
    if s.startswith("[") and s.endswith("]"):
        inner = s[1:-1].strip()
        if not inner:
            return []
        return [parse_ts_default(part) for part in inner.split(",") if part.strip()]
    if re.fullmatch(r"-?\d+", s):
        return int(s)
    if re.fullmatch(r"-?\d+(?:\.\d+)?", s):
        num = float(s)
        return int(num) if num.is_integer() else num
    if s.startswith("'") and s.endswith("'"):
        return s[1:-1]
    if s.startswith('"') and s.endswith('"'):
        return s[1:-1]
    return s


def kotlin_settings_info() -> tuple[dict[str, dict[str, Any]], dict[str, list[str]]]:
    text = (ROOT / "shared/src/commonMain/kotlin/com/beautifulquran/data/Settings.kt").read_text(encoding="utf-8")
    body = re.search(r"data class Settings\((.*?)\n\)", text, re.S).group(1)
    cleaned = strip_comments(body)
    fields: dict[str, dict[str, Any]] = {}
    for m in re.finditer(r"^\s*val\s+(\w+)\s*:\s*([^=,\n]+?)\s*=\s*([^,\n]+)", cleaned, re.M):
        name, raw_type, raw_default = m.group(1), m.group(2).strip(), m.group(3).strip()
        fields[name] = {"rawType": raw_type, "type": norm_kt_type(raw_type), "rawDefault": raw_default}
    models = (ROOT / "shared/src/commonMain/kotlin/com/beautifulquran/data/model/Models.kt").read_text(encoding="utf-8")
    enums: dict[str, list[str]] = {}
    for info in fields.values():
        rt = info["rawType"]
        if rt not in enums and rt not in ("Int", "Long", "Float", "Double", "Boolean", "String") and "<" not in rt:
            vals = parse_kt_enum_values(text, rt) or parse_kt_enum_values(models, rt)
            if vals is not None:
                enums[rt] = vals
    for info in fields.values():
        info["default"] = parse_kt_default(info["rawDefault"], enums)
    return fields, enums


def web_settings_info() -> tuple[dict[str, dict[str, Any]], dict[str, list[str]]]:
    text = (ROOT / "web/src/data/settings.ts").read_text(encoding="utf-8")
    brush_text = (ROOT / "web/src/ui/kit/brushMark.ts").read_text(encoding="utf-8")
    body = re.search(r"export interface Settings \{(.*?)\n\}", text, re.S).group(1)
    cleaned_body = strip_comments(body)
    fields: dict[str, dict[str, Any]] = {}
    for m in re.finditer(r"^\s*(\w+)\s*:\s*([^\n]+)", cleaned_body, re.M):
        name, raw_type = m.group(1), m.group(2).strip()
        fields[name] = {"rawType": raw_type, "type": norm_ts_type(raw_type)}

    if "...(shared.settingsDefaults()" not in text:
        raise SystemExit("web settings.ts no longer takes its shared defaults from Kotlin")
    defaults_body = re.search(r"const WEB_DEFAULTS = \{(.*?)\n\}", text, re.S).group(1)
    cleaned_defaults = strip_comments(defaults_body)
    for m in re.finditer(r"^\s*(\w+)\s*:\s*(.+?),?\s*$", cleaned_defaults, re.M):
        name, raw_default = m.group(1), m.group(2).strip()
        if name in fields:
            fields[name]["default"] = parse_ts_default(raw_default)

    enums: dict[str, list[str]] = {}
    for info in fields.values():
        rt = info["rawType"]
        if rt not in enums and rt not in ("number", "boolean", "string") and not rt.endswith("[]"):
            vals = parse_ts_union_enum(text, rt)
            if vals is None:
                vals = parse_ts_union_enum(brush_text, rt)
            if vals is not None:
                enums[rt] = vals
    return fields, enums


def kotlin_models_info() -> dict[str, dict[str, str]]:
    text = (ROOT / "shared/src/commonMain/kotlin/com/beautifulquran/data/model/Models.kt").read_text(encoding="utf-8")
    models: dict[str, dict[str, str]] = {}
    for m in re.finditer(r"data class (\w+)\((.*?)\n\)", text, re.S):
        name = m.group(1)
        body = strip_comments(m.group(2))
        fields: dict[str, str] = {}
        for fm in re.finditer(r"^\s*val\s+(\w+)\s*:\s*([^=,\n]+)", body, re.M):
            fields[fm.group(1)] = norm_kt_type(fm.group(2))
        models[name] = fields
    return models


def web_models_info() -> dict[str, dict[str, str]]:
    text = (ROOT / "web/src/data/models.ts").read_text(encoding="utf-8")
    models: dict[str, dict[str, str]] = {}
    # Match multi-line interfaces (all shared models are multi-line) and single-line interfaces (RunsOnInto).
    for m in re.finditer(r"export interface (\w+)\s*\{(.*?)\}", text, re.S):
        name = m.group(1)
        body = strip_comments(m.group(2))
        fields: dict[str, str] = {}
        for fm in re.finditer(r"(\w+)\??\s*:\s*([^;\n}]+)", body):
            fields[fm.group(1)] = norm_ts_type(fm.group(2))
        models[name] = fields
    return models


def check_stale(
    label: str,
    allowlist: set[str],
    present: set[str],
    other_mapped: set[str],
    errors: list[str],
) -> None:
    for entry in sorted(allowlist):
        if entry not in present:
            errors.append(f"stale {label} entry {entry!r} (no longer exists)")
        elif entry in other_mapped:
            errors.append(f"redundant {label} entry {entry!r} (now shared on both platforms)")


def build() -> tuple[dict[str, Any], list[str]]:
    kt_s, kt_enums = kotlin_settings_info()
    web_s, web_enums = web_settings_info()
    kt_m = kotlin_models_info()
    web_m = web_models_info()
    errors: list[str] = []

    kt_s_names = set(kt_s)
    web_s_names = set(web_s)

    # Validate renames exist on both sides and don't overlap platform-only lists.
    for kt_name, web_name in sorted(SETTINGS_RENAMES.items()):
        if kt_name not in kt_s_names:
            errors.append(f"stale SETTINGS_RENAMES key {kt_name!r} (not in Kotlin Settings)")
        if web_name not in web_s_names:
            errors.append(f"stale SETTINGS_RENAMES target {web_name!r} (not in web Settings)")
        if kt_name in ANDROID_ONLY_SETTINGS:
            errors.append(f"SETTINGS_RENAMES key {kt_name!r} also listed in ANDROID_ONLY_SETTINGS")
        if web_name in WEB_ONLY_SETTINGS:
            errors.append(f"SETTINGS_RENAMES target {web_name!r} also listed in WEB_ONLY_SETTINGS")

    web_names_from_kt = {SETTINGS_RENAMES.get(f, f) for f in kt_s_names}
    kt_names_from_web = {
        {v: k for k, v in SETTINGS_RENAMES.items()}.get(f, f) for f in web_s_names
    }
    shared_settings = sorted(web_names_from_kt & web_s_names)

    # Unclassified settings on either side.
    for f in sorted(kt_s_names):
        mapped = SETTINGS_RENAMES.get(f, f)
        if mapped not in web_s_names and f not in ANDROID_ONLY_SETTINGS:
            errors.append(f"Kotlin Settings field {f!r} is neither in web Settings nor ANDROID_ONLY_SETTINGS/RENAMES")
    for f in sorted(web_s_names):
        if f not in web_names_from_kt and f not in WEB_ONLY_SETTINGS:
            errors.append(f"Web Settings field {f!r} is neither shared nor WEB_ONLY_SETTINGS")

    # Stale or redundant platform-only settings entries.
    check_stale("ANDROID_ONLY_SETTINGS", ANDROID_ONLY_SETTINGS, kt_s_names, kt_names_from_web, errors)
    check_stale("WEB_ONLY_SETTINGS", WEB_ONLY_SETTINGS, web_s_names, web_names_from_kt, errors)

    # Shared settings: type, default, and enum value parity.
    reverse_renames = {v: k for k, v in SETTINGS_RENAMES.items()}
    shared_settings_spec: dict[str, dict[str, Any]] = {}
    shared_enums_spec: dict[str, list[str]] = {}
    for web_name in shared_settings:
        kt_name = reverse_renames.get(web_name, web_name)
        kf = kt_s[kt_name]
        wf = web_s[web_name]
        if kf["type"] != wf["type"]:
            errors.append(f"Settings.{web_name} type mismatch: Kotlin {kf['rawType']} ({kf['type']}) vs web {wf['rawType']} ({wf['type']})")
        if "default" in wf:
            errors.append(f"Settings.{web_name} is shared: its default belongs in Kotlin, not WEB_DEFAULTS")
        kt_ev = kt_enums.get(kf["rawType"])
        web_ev = web_enums.get(wf["rawType"])
        if kt_ev is not None or web_ev is not None:
            if kt_ev != web_ev:
                errors.append(f"Enum {kf['rawType']} mismatch: Kotlin {kt_ev} vs web {web_ev}")
            elif kt_ev is not None:
                shared_enums_spec[kf["rawType"]] = kt_ev
        entry: dict[str, Any] = {"type": kf["type"], "default": kf["default"]}
        if kt_name != web_name:
            entry["kotlinName"] = kt_name
        shared_settings_spec[web_name] = entry

    # Models: classification, staleness, fields, and normalized types.
    kt_m_names = set(kt_m)
    web_m_names = set(web_m)
    shared_models = sorted(kt_m_names & web_m_names)

    for name in sorted(kt_m_names):
        if name not in web_m_names and name not in ANDROID_ONLY_MODELS:
            errors.append(f"Kotlin model {name!r} is neither in web models nor ANDROID_ONLY_MODELS")
    for name in sorted(web_m_names):
        if name not in kt_m_names and name not in WEB_ONLY_MODELS:
            errors.append(f"Web model {name!r} is neither shared nor WEB_ONLY_MODELS")

    check_stale("ANDROID_ONLY_MODELS", ANDROID_ONLY_MODELS, kt_m_names, web_m_names, errors)
    check_stale("WEB_ONLY_MODELS", WEB_ONLY_MODELS, web_m_names, kt_m_names, errors)

    for model_name, allow in sorted(ANDROID_ONLY_MODEL_FIELDS.items()):
        if model_name not in kt_m:
            errors.append(f"stale ANDROID_ONLY_MODEL_FIELDS model {model_name!r}")
            continue
        check_stale(
            f"ANDROID_ONLY_MODEL_FIELDS[{model_name}]",
            allow,
            set(kt_m[model_name]),
            set(web_m.get(model_name, {})),
            errors,
        )
    for model_name, allow in sorted(WEB_ONLY_MODEL_FIELDS.items()):
        if model_name not in web_m:
            errors.append(f"stale WEB_ONLY_MODEL_FIELDS model {model_name!r}")
            continue
        check_stale(
            f"WEB_ONLY_MODEL_FIELDS[{model_name}]",
            allow,
            set(web_m[model_name]),
            set(kt_m.get(model_name, {})),
            errors,
        )

    shared_model_fields_spec: dict[str, dict[str, str]] = {}
    for model_name in shared_models:
        kf = kt_m[model_name]
        wf = web_m[model_name]
        a_only = ANDROID_ONLY_MODEL_FIELDS.get(model_name, set())
        w_only = WEB_ONLY_MODEL_FIELDS.get(model_name, set())
        for fn in sorted(set(kf) - set(wf)):
            if fn not in a_only:
                errors.append(f"Kotlin model field {model_name}.{fn} is neither in web nor ANDROID_ONLY_MODEL_FIELDS")
        for fn in sorted(set(wf) - set(kf)):
            if fn not in w_only:
                errors.append(f"Web model field {model_name}.{fn} is neither in Kotlin nor WEB_ONLY_MODEL_FIELDS")
        field_types: dict[str, str] = {}
        for fn in sorted(set(kf) & set(wf)):
            if kf[fn] != wf[fn]:
                errors.append(f"Model field {model_name}.{fn} type mismatch: Kotlin {kf[fn]} vs web {wf[fn]}")
            field_types[fn] = kf[fn]
        shared_model_fields_spec[model_name] = field_types

    contract: dict[str, Any] = {
        "generatedBy": "tools/generate_web_contract.py — do not hand-edit; run the generator",
        "settings": {
            "shared": shared_settings,
            "androidOnly": sorted(ANDROID_ONLY_SETTINGS),
            "webOnly": sorted(WEB_ONLY_SETTINGS),
            "renames": SETTINGS_RENAMES,
            "spec": shared_settings_spec,
            "enums": dict(sorted(shared_enums_spec.items())),
        },
        "models": {
            "shared": shared_models,
            "androidOnly": sorted(ANDROID_ONLY_MODELS),
            "webOnly": sorted(WEB_ONLY_MODELS),
            "androidOnlyFields": {k: sorted(v) for k, v in sorted(ANDROID_ONLY_MODEL_FIELDS.items())},
            "sharedFields": shared_model_fields_spec,
        },
    }
    return contract, errors


def main() -> int:
    check = "--check" in sys.argv
    contract, errors = build()
    rendered = json.dumps(contract, indent=2, ensure_ascii=False) + "\n"
    if errors:
        print("contract drift (fix source or classify in tools/generate_web_contract.py):", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1
    if check:
        current = OUT.read_text(encoding="utf-8") if OUT.exists() else ""
        if current != rendered:
            print(f"{OUT.relative_to(ROOT)} is stale; run python3 tools/generate_web_contract.py", file=sys.stderr)
            return 1
        print(
            "contract ok:",
            len(contract["settings"]["shared"]), "shared settings,",
            len(contract["settings"]["enums"]), "shared enums,",
            len(contract["models"]["shared"]), "shared models",
        )
        return 0
    OUT.write_text(rendered, encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
