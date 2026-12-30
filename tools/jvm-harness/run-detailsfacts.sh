#!/usr/bin/env bash
# FR1-f (12-23): the Library's Details sheet: what it reads from a file and how it writes it. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
OUT=tools/jvm-harness/out-detailsfacts.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
SEP=":"; CP="$GSON"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; CP=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 --release 11 -cp "$GSON" -d "$OUT" \
  app/src/main/java/com/fadcam/ui/library/DetailsFacts.java app/src/main/java/com/fadcam/ui/library/LibraryClock.java \
  app/src/main/java/cc/joycreator/clock/Ago.java \
  tools/jvm-harness/DetailsFactsTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT${SEP}$CP" DetailsFactsTest
