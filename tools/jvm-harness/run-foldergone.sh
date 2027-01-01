#!/usr/bin/env bash
# FOLDER-delete (12-30): what is deleted from the synced folder goes to the Trash, and what only looks like a deletion does not.
# The REAL JoyFolder, notes, pass and shelves on a temporary folder, with a sync tool that works from outside. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-foldergone.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-foldergone.$$
trap 'case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; esac' EXIT
mkdir -p "$OUT/tmp"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java studiokit/src/main/java/cc/joycreator/foldergone/*.java \
  tools/jvm-harness/foldergone/*.java || exit 1
bad=0
for t in GonePassTest ShelvesTest FirstLookTest SyncRecordTest LooksTest NewerWorkTest; do
  java -Dfile.encoding=UTF-8 -Djava.io.tmpdir="$OUT/tmp" -cp "$OUT${SEP}$GSON" cc.joycreator.foldergone.$t || bad=1
done
exit $bad
