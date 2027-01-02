#!/usr/bin/env bash
# Android framework checks in a temporary package on a disposable emulator.
set -euo pipefail
cd "$(dirname "$0")/../.."
case "${1:-}" in
    image)
        class=ImageSamplerCheck
        success=image-sampler-passed
        sources=(tests/android/ImageSamplerCheck.java)
        ;;
    rotation)
        class=RotationShelfCheck
        success=rotation-shelf-passed
        sources=(experiments/RotationStudy.java experiments/android/NumberedShelf.java experiments/android/RotationShelfCheck.java)
        ;;
    *) echo "Usage: bash $0 image|rotation" >&2; exit 2 ;;
esac
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${ANDROID_SERIAL:?Select a disposable Android emulator}"
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
device=(adb -s "$ANDROID_SERIAL")
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]]
platform="$ANDROID_HOME/platforms/android-36/android.jar"
tools="$ANDROID_HOME/build-tools/${BUILD_TOOLS:-35.0.0}"
mkdir -p .build
work=$(mktemp -d "$PWD/.build/frameworkcheck.XXXXXXXX")
package=io.github.wetypeglass.frameworkcheck.t${work##*.}
installed=false
function cleanup_framework_check() {
    local code=$?
    if [[ "$installed" == true ]]; then
        "${device[@]}" uninstall "$package" || code=1
    fi
    rm -rf -- "$work"
    exit "$code"
}
trap cleanup_framework_check EXIT
mkdir "$work/classes" "$work/dex"
cat > "$work/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$package">
    <uses-sdk android:minSdkVersion="33" android:targetSdkVersion="36"/>
    <application android:allowBackup="false"/>
    <instrumentation android:name="io.github.wetypeglass.$class" android:targetPackage="$package"/>
</manifest>
EOF
javac --release 17 -proc:none -encoding UTF-8 -classpath "$platform" -sourcepath app/src/main/java \
    -d "$work/classes" "${sources[@]}"
jar cf "$work/input.jar" -C "$work/classes" .
"$tools/d8" --lib "$platform" --min-api 33 --output "$work/dex" "$work/input.jar"
"$tools/aapt2" link -I "$platform" --manifest "$work/AndroidManifest.xml" -o "$work/raw.apk"
jar --update --file "$work/raw.apk" --no-compress -C "$work/dex" classes.dex
"$tools/zipalign" 4 "$work/raw.apk" "$work/aligned.apk"
keytool -genkeypair -keyalg RSA -keysize 2048 -validity 1 -dname CN=Emulator \
    -keystore "$work/temporary.p12" -alias test -storepass android -storetype PKCS12
"$tools/apksigner" sign --ks "$work/temporary.p12" --ks-pass pass:android \
    --out "$work/test.apk" "$work/aligned.apk"
[[ -z "$("${device[@]}" shell pm list packages "$package" | tr -d '\r')" ]]
"${device[@]}" install --no-streaming "$work/test.apk"
installed=true
"${device[@]}" shell am instrument -w "$package/io.github.wetypeglass.$class" \
    | tr -d '\r' | tee "$work/out.log"
grep -qx "INSTRUMENTATION_RESULT: checks=$success" "$work/out.log"
grep -qx 'INSTRUMENTATION_CODE: -1' "$work/out.log"
if [[ "$class" == RotationShelfCheck ]]; then
    "${device[@]}" shell am force-stop "$package"
    "${device[@]}" shell am instrument -w -e stage reopen "$package/io.github.wetypeglass.$class" \
        | tr -d '\r' | tee "$work/reopened.log"
    grep -qx 'INSTRUMENTATION_RESULT: checks=rotation-reopen-passed' "$work/reopened.log"
    grep -qx 'INSTRUMENTATION_CODE: -1' "$work/reopened.log"
fi
