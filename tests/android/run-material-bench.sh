#!/usr/bin/env bash
# Runs in a temporary Android shell process. No APK install or IME restart.
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the test device}"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
platform="$ANDROID_HOME/platforms/android-36/android.jar"
build_tools="${BUILD_TOOLS:-36.0.0}"
src=app/src/main/java/io/github/wetypeglass
shaders=app/src/main/assets/shaders
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/gen"
python3 - "$shaders" "$work/gen/ShaderSources.java" <<'PY'
import pathlib, sys

shader_dir = pathlib.Path(sys.argv[1])
out_file = pathlib.Path(sys.argv[2])
marker = "// @include palette_field.agsl"
field = (shader_dir / "palette_field.agsl").read_text(encoding="utf-8").replace("\r\n", "\n")

def expand(name):
    text = (shader_dir / name).read_text(encoding="utf-8").replace("\r\n", "\n")
    assert marker in text, name
    return text.replace(marker, field)

def java_literal(text):
    escaped = text.replace("\\", "\\\\").replace('"', '\\"').replace("\r", "").replace("\n", '\\n"\n            + "')
    return '"' + escaped + '"'

out_file.write_text(
    "package io.github.wetypeglass;\n\n"
    "final class ShaderSources {\n"
    "    private ShaderSources() {}\n"
    f"    static final String GLASS_SHEET = {java_literal(expand('glass_sheet.agsl'))};\n"
    f"    static final String KEY_BUBBLE = {java_literal(expand('key_bubble.agsl'))};\n"
    f"    static final String PLATE_BACKDROP = {java_literal(expand('plate_backdrop.agsl'))};\n"
    "}\n",
    encoding="utf-8",
)
PY
javac --release 17 -proc:none -encoding UTF-8 -classpath "$platform" -d "$work/classes" \
    "$work/gen/ShaderSources.java" \
    "$src"/{GlassMaterial,GlassStyle,GradientPalette,PressMotion,BackspaceMotion,DayCycle,Optics}.java \
    tests/android/MaterialBench.java
jar cf "$work/input.jar" -C "$work/classes" .
"$ANDROID_HOME/build-tools/$build_tools/d8" --lib "$platform" --min-api 33 \
    --output "$work/bench.jar" "$work/input.jar"
remote=$(adb shell 'mktemp -d /data/local/tmp/wtg-bench.XXXXXXXX' | tr -d '\r')
[[ "$remote" =~ ^/data/local/tmp/wtg-bench\.[a-zA-Z0-9]+$ ]]
trap 'adb shell "rm -f $remote/bench.jar && rmdir $remote" || true; rm -rf -- "$work"' EXIT
adb push "$work/bench.jar" "$remote/bench.jar"
adb shell "chmod 444 $remote/bench.jar && CLASSPATH=$remote/bench.jar app_process /system/bin io.github.wetypeglass.MaterialBench"
