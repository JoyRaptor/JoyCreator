#!/usr/bin/env bash
# Edge hunt 12-22: words typed on a full phone are kept, and a refused write leaves no half file.
# The REAL DocDrafts and JoyFolder on a temporary folder. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-docdrafts.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-docdrafts.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/jvm-harness/docdrafts/DocDraftsTest.java app/src/main/java/com/fadcam/ui/library/DocDrafts.java || exit 1
java -cp "$OUT${SEP}$GSON" com.fadcam.ui.library.DocDraftsTest
