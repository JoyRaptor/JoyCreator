#!/usr/bin/env bash
# Opening a long raw (fragmented) recording: no scan on the main thread, the index kept for the next open, the seekable
# copy made once and never half (owner 12-19: Studio froze 15 s on a 54-minute recording, then Android closed it).
#
# The real cc.joycreator.film against stubs-fmp4 (no Media3, no Gradle cache needed).
#
# Usage:  bash tools/jvm-harness/run-fmp4open.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$ANDROID_JAR" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
OUT=tools/jvm-harness/out-fmp4open
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java
TESTS="tools/jvm-harness/RawFilmTest.java tools/jvm-harness/PieceShelfTest.java"
S=tools/jvm-harness
javac -nowarn -encoding UTF-8 -Xprefer:source -d "$OUT" -cp "$ANDROID_JAR" \
  -sourcepath "$S/stubs-fmp4$SEP$S/stubs-clipwarp$SEP$S/stubs$SEP$SRC${SEP}studiokit/src/main/java" $TESTS || exit 1
java -cp "$OUT$SEP$ANDROID_JAR" RawFilmTest || exit 1
java -cp "$OUT$SEP$ANDROID_JAR" cc.joycreator.film.PieceShelfTest
