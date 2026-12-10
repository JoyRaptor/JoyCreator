#!/usr/bin/env bash
# P084 (2026-12-09): earlier versions of the person's work, kept when the folder writes over a file.
# The REAL JoyFolder and Versions on a temporary folder. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-versions.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-versions.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/jvm-harness/versions/VersionsTest.java tools/jvm-harness/versions/PresetFilesTest.java || exit 1
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.VersionsTest || exit 1
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.PresetFilesTest
