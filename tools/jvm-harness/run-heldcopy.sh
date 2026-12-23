#!/usr/bin/env bash
# 12-22: nothing on the screen waits for a copy into the Joy Creator folder (HeldCopyTest), then the folder's own tests.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
OUT=tools/jvm-harness/out-heldcopy
mkdir -p "$OUT"
SEP=":"; CP="$GSON"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; CP=$(cygpath -w "$GSON");; esac
H=tools/jvm-harness
javac -nowarn -encoding UTF-8 -cp "$CP" -d "$OUT" -sourcepath "$H/heldcopy/stubs${SEP}$H/joybot-bench/shim${SEP}$H/stubs${SEP}studiokit/src/main/java${SEP}app/src/main/java" \
  $H/heldcopy/HeldCopyTest.java || exit 1
java -cp "$OUT${SEP}$CP" HeldCopyTest app/src/main/java/com/fadcam/joyfolder/studio/StudioMirror.java || exit 1
bash tools/joyfolder-tests/run.sh
