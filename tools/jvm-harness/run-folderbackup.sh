#!/usr/bin/env bash
# BAK-1 (2026-12-18): the whole-folder backup and its restore that never replaces a file.
# The REAL JoyFolder and FolderBackup on a temporary folder. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-folderbackup.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-folderbackup.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/jvm-harness/folderbackup/*.java || exit 1
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.ProjectRefsTest || exit 1   # JF-MIR: one question per file
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.SharedCopyTest || exit 1   # BAK-2: two devices, one folder
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.WhichFolderTest || exit 1   # FOLD-whichfolder: to another folder and back
java -cp "$OUT${SEP}$GSON" com.fadcam.joyfolder.FolderBackupTest
