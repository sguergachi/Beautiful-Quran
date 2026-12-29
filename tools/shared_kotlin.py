"""Where the app's Kotlin lives, and how the tools here compile parts of it.

The pure logic is in the `:shared` module (Android and the web both build it);
everything that touches Android is in `:app`. The tools compile a handful of
the production files directly with `kotlinc`, so they always audit the real
code and never a copy.
"""
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP_REL = "app/src/main/java/com/beautifulquran"
SHARED_REL = "shared/src/commonMain/kotlin/com/beautifulquran"
_PLATFORM = ROOT / SHARED_REL / "domain/Platform.kt"
_PLATFORM_JVM = ROOT / "shared/src/jvmMain/kotlin/com/beautifulquran/domain/Platform.jvm.kt"


def relative(name):
    """Repo-relative path of a production file named like `domain/HighlightEngine.kt`."""
    found = [f"{base}/{name}" for base in (SHARED_REL, APP_REL) if (ROOT / base / name).is_file()]
    if len(found) != 1:
        raise FileNotFoundError(f"{name}: expected in exactly one of :shared and :app, found {found}")
    return found[0]


def source(name):
    return ROOT / relative(name)


def compile_jar(sources, jar):
    """Compile [sources] into a runnable [jar], with the shared module's platform layer."""
    subprocess.run([
        "kotlinc", "-Xmulti-platform", "-Xexpect-actual-classes",
        "-Xfragments=common,jvm", "-Xfragment-refines=jvm:common",
        f"-Xfragment-sources=common:{_PLATFORM}",
        *[f"-Xfragment-sources=jvm:{p}" for p in (_PLATFORM_JVM, *sources)],
        str(_PLATFORM), str(_PLATFORM_JVM), *map(str, sources),
        "-include-runtime", "-d", str(jar),
    ], check=True)
