#!/usr/bin/env bash
# Runs in a temporary Android shell process. No APK install or IME restart.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ "$#" -gt 1 || ( "$#" -eq 1 && "$1" != --compile-only ) ]]; then
    echo "Usage: bash tests/android/run-material-bench.sh [--compile-only]" >&2
    exit 2
fi
if [[ "${1:-}" != --compile-only ]]; then
    : "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the test device}"
fi
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
platform="$ANDROID_HOME/platforms/android-36/android.jar"
mkdir -p .build
work=$(mktemp -d "$PWD/.build/material-bench.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes"
python3 -B tests/shader_sources.py "$work/gen"
javac --release 17 -proc:none -encoding UTF-8 -classpath "$platform" -d "$work/classes" \
    "$work/gen/ShaderSources.java" @tests/android/material-bench.args
if [[ "${1:-}" == --compile-only ]]; then exit 0; fi
jar cf "$work/input.jar" -C "$work/classes" .
"$ANDROID_HOME/build-tools/${BUILD_TOOLS:-35.0.0}/d8" --lib "$platform" --min-api 33 \
    --output "$work/bench.jar" "$work/input.jar"
remote=$(adb shell 'mktemp -d /data/local/tmp/wtg-bench.XXXXXXXX' | tr -d '\r')
[[ "$remote" =~ ^/data/local/tmp/wtg-bench\.[a-zA-Z0-9]+$ ]]
trap 'adb shell "rm -f $remote/bench.jar && rmdir $remote" || true; rm -rf -- "$work"' EXIT
adb push "$work/bench.jar" "$remote/bench.jar"
adb shell "chmod 444 $remote/bench.jar && CLASSPATH=$remote/bench.jar app_process /system/bin io.github.wetypeglass.MaterialBench"
