#!/usr/bin/env python3
"""Regenerate or check web parity fixtures from the production Kotlin engines.

Compiles HighlightEngine + TajweedPacing (and their model) with kotlinc,
runs tools/ExportParityFixtures.kt, and writes (or diffs with --check)
web/src/domain/__fixtures__/parity.json. CI/web tests consume that file;
a Kotlin behaviour change that is not reflected in the committed fixture
fails `--check`, and a Kotlin behaviour change not reflected in TypeScript
turns the Vitest fixture test red after regeneration.

Usage:
  python3 tools/export_parity_fixtures.py           # rewrite parity.json
  python3 tools/export_parity_fixtures.py --check   # fail if parity.json is stale
"""
import difflib
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCES = [
    ROOT / "app/src/main/java/com/beautifulquran/data/model/Models.kt",
    ROOT / "app/src/main/java/com/beautifulquran/domain/HighlightEngine.kt",
    ROOT / "app/src/main/java/com/beautifulquran/domain/TajweedPacing.kt",
    ROOT / "tools/ExportParityFixtures.kt",
]
OUT = ROOT / "web/src/domain/__fixtures__/parity.json"


def main() -> int:
    check = "--check" in sys.argv[1:]
    for src in SOURCES:
        if not src.exists():
            print(f"missing source: {src}", file=sys.stderr)
            return 1
    with tempfile.TemporaryDirectory(prefix="parity-fixtures-") as tmp:
        jar = Path(tmp) / "fixtures.jar"
        generated = Path(tmp) / "parity.json"
        cmd = ["kotlinc", *map(str, SOURCES), "-include-runtime", "-d", str(jar)]
        print("+", " ".join(cmd))
        subprocess.run(cmd, check=True)
        subprocess.run(["java", "-jar", str(jar), str(generated)], check=True)
        new_text = generated.read_text(encoding="utf-8")
        if check:
            old_text = OUT.read_text(encoding="utf-8") if OUT.exists() else ""
            if old_text != new_text:
                print(
                    f"{OUT.relative_to(ROOT)} is stale; run python3 tools/export_parity_fixtures.py",
                    file=sys.stderr,
                )
                diff = list(
                    difflib.unified_diff(
                        old_text.splitlines(keepends=True),
                        new_text.splitlines(keepends=True),
                        fromfile=f"a/{OUT.relative_to(ROOT)}",
                        tofile=f"b/{OUT.relative_to(ROOT)}",
                    )
                )
                sys.stderr.writelines(diff[:120])
                if len(diff) > 120:
                    print(f"... ({len(diff) - 120} more diff lines)\n", file=sys.stderr)
                return 1
            print(f"parity fixtures ok: {OUT.relative_to(ROOT)} ({len(new_text)} bytes)")
            return 0
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(new_text, encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
