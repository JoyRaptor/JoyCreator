#!/usr/bin/env bash
# LateFilmTest - PLAY-g3 (12-29): a film in pieces whose clock does not start at 0 plays from 0, in step with its words, and
# is not offered an end it never lost. The app's own reader on the real Media3; ffmpeg makes the films, so it needs ffmpeg.
# OLD=<commit> runs that commit's cc.joycreator.film, where it fails (8958896e4f).
set -u
cd "$(dirname "$0")/../.." || exit 1
command -v ffmpeg > /dev/null || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi
CP="$ANDROID_JAR"
for m in common container datasource decoder exoplayer extractor; do
  J=$(ls -d "$M3/libraries/$m"/buildout/intermediates/compile_library_classes_jar/*/*/classes.jar 2>/dev/null | tail -1)
  if [ -z "$J" ]; then echo "NOT RUN: the whole suite: no built Media3 on this machine"; exit 77; fi
  CP="$CP;$J"
done
G="$HOME/.gradle/caches/modules-2/files-2.1"
for j in $(ls -d "$G"/com.google.guava/guava/*/*/guava-*-jre.jar | tail -1) $(ls -d "$G"/com.google.guava/failureaccess/*/*/*.jar | grep -v sources | tail -1) \
         $(ls -d "$G"/androidx.annotation/annotation-jvm/*/*/*.jar | grep -v sources | tail -1); do CP="$CP;$(echo "$j" | sed 's|^/c/|C:/|')"; done

OUT=tools/jvm-harness/out-latefilm
SRC=app/src/main/java
if [ -n "${OLD:-}" ]; then
  OUT=$OUT-old; SRC=$OUT/src
fi
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/src/cc/joycreator/film"
if [ -n "${OLD:-}" ]; then
  for f in $(git ls-tree --name-only "$OLD:app/src/main/java/cc/joycreator/film"); do
    git show "$OLD:app/src/main/java/cc/joycreator/film/$f" > "$SRC/cc/joycreator/film/$f" || exit 1
  done
fi
S=tools/jvm-harness
# the reader's log lines only; everything else is the real thing
javac -nowarn -encoding UTF-8 -d "$OUT/classes" -cp "$CP" -sourcepath "$SRC;app/src/main/java;studiokit/src/main/java" \
  $S/stubs-fmp4/com/fadcam/FLog.java $S/stubs-fmp4/com/fadcam/Log.java $S/stubs-fmp4/androidx/annotation/OptIn.java $S/latefilm/*.java $S/LateFilmTest.java 2>&1 | grep -v "^Note:\|warning"
[ -f "$OUT/classes/cc/joycreator/film/LateFilmTest.class" ] || { echo "it did not compile"; exit 1; }
java -cp "$OUT/classes;$CP" cc.joycreator.film.LateFilmTest
