#!/usr/bin/env bash
# Runs in a temporary Android shell process. No APK install or IME restart.
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the test device}"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
platform="$ANDROID_HOME/platforms/android-36/android.jar"
src=app/src/main/java/io/github/wetypeglass
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes"
javac --release 17 -proc:none -encoding UTF-8 -classpath "$platform" -d "$work/classes" \
    "$src"/{GlassMaterial,GlassStyle,GradientPalette,PressMotion,DayCycle,Optics}.java \
    tests/android/MaterialBench.java
jar cf "$work/input.jar" -C "$work/classes" .
"$ANDROID_HOME/build-tools/35.0.0/d8" --lib "$platform" --min-api 33 \
    --output "$work/bench.jar" "$work/input.jar"
remote=$(adb shell 'mktemp -d /data/local/tmp/wtg-bench.XXXXXXXX' | tr -d '\r')
[[ "$remote" =~ ^/data/local/tmp/wtg-bench\.[a-zA-Z0-9]+$ ]]
trap 'adb shell "rm -f $remote/bench.jar && rmdir $remote" || true; rm -rf -- "$work"' EXIT
adb push "$work/bench.jar" "$remote/bench.jar"
adb shell "chmod 444 $remote/bench.jar && CLASSPATH=$remote/bench.jar app_process /system/bin io.github.wetypeglass.MaterialBench"
