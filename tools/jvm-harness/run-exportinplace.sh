#!/usr/bin/env bash
# STU-5e (2026-12-10): an export written in place in the Joy Creator folder and moved into its place,
# not copied there after the export. The REAL JoyFolder on a temporary folder. Plain javac, no Gradle.
# LIB-indexrace (12-31): and the app and its export, two processes over that folder, stopped in each other's file work (TwoProcessesTest).
# Usage:  bash tools/jvm-harness/run-exportinplace.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-exportinplace.$$
trap 'case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; esac' EXIT
mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/jvm-harness/exportinplace/*.java || exit 1
bad=0
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.ExportInPlaceTest || bad=1
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.TwoProcessesTest || bad=1
exit $bad
