#!/usr/bin/env bash
# The lobby's memory of itself (12-23): put away and read back, whole or not at all. Plain javac, no Gradle, no Android.
# Usage:  bash tools/jvm-harness/run-lobbynote.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-lobbynote.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';' ;; *) SEP=':' ;; esac
javac -nowarn -encoding UTF-8 -proc:none -d "$OUT" $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  -sourcepath "app/src/main/java${SEP}studiokit/src/main/java${SEP}tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/lobby/LobbyNote.java tools/jvm-harness/LobbyNoteTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/lobby/LobbyNoteTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.lobby.LobbyNoteTest
