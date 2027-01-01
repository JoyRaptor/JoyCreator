#!/usr/bin/env bash
# FR1-engine: the film of a take (the REAL TakeFilm, TakeZero and FileLine) when its file fails it: whoever films is told at
# once, so the take goes on in another file. The file itself is a stand-in. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-record-film.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-record-film.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs \
  $(find tools/jvm-harness/stubs-record -name '*.java') tools/jvm-harness/stubs/com/fadcam/FLog.java \
  app/src/main/java/com/fadcam/media/FilmFile.java \
  app/src/main/java/com/fadcam/media/FileLine.java \
  app/src/main/java/com/fadcam/media/TakeZero.java \
  app/src/main/java/com/fadcam/media/TakeFilm.java \
  app/src/main/java/com/fadcam/media/WholeDue.java \
  app/src/main/java/cc/joycreator/record/TakeTimes.java \
  tools/jvm-harness/record/TakeFilmTest.java || exit 1
java -cp "$OUT" com.fadcam.media.TakeFilmTest
