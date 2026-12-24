#!/usr/bin/env bash
# Builds the speech check and signs it AND a copy of the Play test APK with the project's debug key (never the upload key).
# Usage: bash tools/play/speech-check/build.sh <unsigned playReleaseApk, or none for the check alone> <out folder>
set -euo pipefail
here="$(cygpath -m "$(cd "$(dirname "$0")" && pwd)")"; play="$(cygpath -m "$1")"; mkdir -p "$2"; o="$(cygpath -m "$(cd "$2" && pwd)")"
sdk="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; bt="$sdk/build-tools/36.0.0"; jar="$sdk/platforms/android-36/android.jar"
key="$(cygpath -m "$HOME")/.android/debug.keystore"
w="$(cygpath -m "$(mktemp -d)")"; mkdir -p "$w/assets" "$w/classes"
cp "$here/../../cloud/emulator/assets/sh1b/TEST_speech.mp4" "$here/../../../app/src/debug/assets/ptk/synthetic-face.mp4" "$w/assets/"
ffmpeg -v error -y -f lavfi -i color=c=black:s=320x240:r=15 -f lavfi -i anullsrc=r=44100:cl=mono -t 4 \
    -c:v libx264 -pix_fmt yuv420p -c:a aac "$w/assets/TEST_silence.mp4"
"$bt/aapt2" link -o "$w/check.apk" -I "$jar" --manifest "$here/AndroidManifest.xml" -A "$w/assets"
javac -nowarn -source 8 -target 8 -cp "$jar" -d "$w/classes" "$here"/*.java
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$jar" --output "$w" "$w"/classes/cc/joycreator/speechcheck/*.class
(cd "$w" && python -c "import zipfile; zipfile.ZipFile('check.apk','a').write('classes.dex')")
sign() {
    "$bt/zipalign" -f -P 16 4 "$1" "$2.tmp"
    java -jar "$bt/lib/apksigner.jar" sign --ks "$key" --ks-pass pass:android --ks-key-alias androiddebugkey --out "$2" "$2.tmp"
    rm -f "$2.tmp" "$2.idsig"
    java -jar "$bt/lib/apksigner.jar" verify --print-certs "$2" | grep "certificate DN"
}
sign "$w/check.apk" "$o/speech-check.apk"
[ "$1" = none ] || sign "$play" "$o/play-test-debugkey.apk"
ls -l "$o"
