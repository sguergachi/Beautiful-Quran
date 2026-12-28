#!/usr/bin/env python3
"""Regenerate web parity fixtures from the production Kotlin engines.

Compiles HighlightEngine + TajweedPacing (and their model) with kotlinc,
runs tools/ExportParityFixtures.kt, and writes
web/src/domain/__fixtures__/parity.json. CI/web tests consume that file;
a Kotlin behaviour change that is not reflected in the TypeScript ports
turns the Vitest fixture test red after regeneration.
"""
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
    for src in SOURCES:
        if not src.exists():
            print(f"missing source: {src}", file=sys.stderr)
            return 1
    with tempfile.TemporaryDirectory(prefix="parity-fixtures-") as tmp:
        jar = Path(tmp) / "fixtures.jar"
        cmd = ["kotlinc", *map(str, SOURCES), "-include-runtime", "-d", str(jar)]
        print("+", " ".join(cmd))
        subprocess.run(cmd, check=True)
        OUT.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["java", "-jar", str(jar), str(OUT)], check=True)
    print(f"wrote {OUT.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
