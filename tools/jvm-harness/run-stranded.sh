#!/usr/bin/env bash
# FILE-b (2026-12-09): finished work stranded in the app's own folder is copied into the Joy Creator folder
# once it can be reached, and never twice. The REAL StrandedCopy and JoyFolder on temporary folders.
# Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-stranded.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-stranded.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
S=app/src/main/java/com/fadcam/joyfolder/studio
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  $S/StrandedCopy.java \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/jvm-harness/stranded/StrandedCopyTest.java || exit 1
java -cp "$OUT${SEP}$GSON" StrandedCopyTest
