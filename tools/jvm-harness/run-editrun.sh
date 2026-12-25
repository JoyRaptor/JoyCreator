#!/usr/bin/env bash
# W1-P014 hunt (12-25): the player's real edit runner on this computer with its ffmpeg (EditRunTest): leaving halfway, a full
# phone, two hours, no sound, renamed or gone. "run-editrun.sh <case>" runs one. Needs ffmpeg and an Android SDK platform.
set -u
cd "$(dirname "$0")/../.." || exit 1
command -v ffmpeg > /dev/null && command -v ffprobe > /dev/null || { echo "EditRunTest: SKIPPED, no ffmpeg here"; exit 0; }
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$SDK" ] || SDK="$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null | sed 's/\\\(.\)/\1/g')"
[ -d "$SDK" ] || SDK="${LOCALAPPDATA:-/none}/Android/Sdk"
AJ=$(find "$SDK/platforms" -maxdepth 2 -name android.jar 2>/dev/null | sort | tail -1)
[ -n "$AJ" ] || { echo "EditRunTest: SKIPPED, no android.jar here"; exit 0; }
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
OUT=tools/jvm-harness/out-editrun
mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON"); AJ=$(cygpath -w "$AJ");; esac
H=tools/jvm-harness
javac -Xprefer:source -nowarn -encoding UTF-8 -cp "$GSON${SEP}$AJ" -d "$OUT" \
  -sourcepath "$H/editrun/stubs${SEP}$H/heldcopy/stubs${SEP}$H/joybot-bench/shim${SEP}$H/stubs${SEP}studiokit/src/main/java${SEP}app/src/main/java" \
  $H/editrun/EditRunTest.java || exit 1
BAD=0; N=0
for t in ${1:-leftovers open-while-busy phone-fills-up already-full auto-fix-looks-at-all two-hours renamed-meanwhile stop-while-listening no-sound gone}; do
  echo "-- $t"; N=$((N + 1))
  java -cp "$OUT${SEP}$GSON${SEP}$AJ" com.fadcam.ui.player.edit.EditRunTest $t || BAD=$((BAD + 1))
done
echo "EditRunTest: $((N - BAD)) passed, $BAD failed"
[ $BAD = 0 ]
