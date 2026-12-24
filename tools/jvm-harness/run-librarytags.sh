#!/usr/bin/env bash
# Library 12-09: project tags (W1-P082, Tags.json in the folder), the supplies row (W1-P085), pack sizes and
# voiceovers (FILE-1 FILE-d). Plain javac + gson from the Gradle cache, no Gradle; the folder core is compiled
# so Tags.json is read and written on a real folder on disk.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-2.13.2.jar 2>/dev/null | head -1)
if [ -z "$GSON" ]; then GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1); fi
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
OUT=tools/jvm-harness/out-librarytags.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
LIB=app/src/main/java/com/fadcam/ui/library
javac -nowarn -encoding UTF-8 --release 11 -cp "$GSON" -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  $LIB/LibraryKind.java $LIB/Find.java $LIB/LibraryItem.java $LIB/LibraryFilter.java \
  $LIB/ProjectTags.java $LIB/ProjectTagsFile.java $LIB/SupplyGroup.java $LIB/PackContents.java $LIB/ProjectVoiceovers.java \
  tools/jvm-harness/LibraryTagsTest.java || exit 1
java -cp "$OUT${SEP}$GSON" LibraryTagsTest
