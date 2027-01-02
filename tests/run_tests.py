"""The same offline checks for build.ps1 -RunTests and local SDKs."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from shader_sources import generate_shader_sources

ROOT = Path(__file__).resolve().parents[1]
JAVA = Path("app/src/main/java")
TESTS = Path("tests")
PACKAGE = "io.github.wetypeglass."


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True)


def check_java(work, jdk, platform):
    def tool(name):
        return Path(jdk) / "bin" / (name + (".exe" if os.name == "nt" else "")) if jdk else name

    javac = (tool("javac"), "--release", "17", "-proc:none", "-encoding", "UTF-8")
    java = (tool("java"), "-ea")
    unit, host, bench = (work / name for name in ("unit", "host", "bench"))
    for path in (unit, host, bench):
        path.mkdir()
    shader = generate_shader_sources(work)
    # Compile dependencies from the real app. Discover new test mains automatically.
    tests = sorted((ROOT / TESTS).glob("*Test.java"))
    run(*javac, "-classpath", platform, "-sourcepath", JAVA, "-d", unit, shader, *tests)
    for test in tests:
        cp = os.pathsep.join((str(unit), str(platform))) if test.stem in {"EditorToneTest", "ImeSurfaceTest", "ThemeLibraryTest"} else unit
        args = [ROOT / "gallery"] if test.stem == "GalleryTest" else []
        run(*java, "-cp", cp, PACKAGE + test.stem, *args)
        print("Passed:", test.stem, flush=True)

    # Keep the fake Android / Xposed runtime off both the unit and APK classpaths.
    fixtures = TESTS / "host"
    sources = sorted((ROOT / fixtures).rglob("*.java"))
    run(*javac, "-classpath", host, "-sourcepath", JAVA, "-d", host, shader, *sources)
    for test in sources:
        if test.name.endswith("Test.java"):
            cases = ["legacy", "ambiguous", "preview", "own", "stopped"] if test.stem == "StyleReaderTest" else [None]
            for case in cases:
                args = [case] if case else []
                run(*java, "-cp", host, PACKAGE + test.stem, *args)
                print("Passed:", test.stem, *args, flush=True)

    # Use exactly the device benchmark's compilation inputs, without adb.
    run(*javac, "-classpath", platform, "-d", bench, shader, "@tests/android/material-bench.args")
    print("Passed: Android MaterialBench compilation", flush=True)
    run(*javac, "-classpath", platform, "-sourcepath", JAVA, "-d", bench,
        TESTS / "android/ImageSamplerCheck.java")
    print("Passed: Android image sampler check compilation", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--platform", type=Path, help="path to android-36/android.jar")
    parser.add_argument("--skip-skia", action="store_true", help="explicitly omit Skia material checks")
    args = parser.parse_args()
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    platform = args.platform or (Path(sdk) / "platforms/android-36/android.jar" if sdk else None)
    if not platform or not platform.is_file():
        parser.error("set ANDROID_HOME or pass --platform <android-36/android.jar>")
    cache = ROOT / ".build"
    cache.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="checks-", dir=cache) as work:
        check_java(Path(work), args.jdk, platform.resolve())
    run(sys.executable, "-B", TESTS / "android/test_panel_frames.py")
    run(sys.executable, "-B", TESTS / "android/test_page_targets.py")
    run(sys.executable, "-B", TESTS / "android/test_hold_frames.py")
    if args.skip_skia:
        print("Skipped Skia material and ramp checks (--skip-skia).")
        return
    run(sys.executable, "-B", TESTS / "material_test.py")
    ramp = [sys.executable, "-B", TESTS / "ramp_render_test.py", "--platform", platform.resolve()]
    if args.jdk:
        ramp.extend(("--jdk", args.jdk))
    run(*ramp)


if __name__ == "__main__":
    main()
