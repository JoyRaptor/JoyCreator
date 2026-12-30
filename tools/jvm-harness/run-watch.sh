#!/usr/bin/env bash
# A take that waits for movement: what makes it begin and what does not, over drawn scenes. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-watch.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=${OUT:-tools/jvm-harness/out-watch.$$}
# What is removed at the end is this script's own folder and nothing else, whatever OUT was set to from outside.
case "$OUT" in
  *..*|*[[:space:]]*) echo "refused: OUT=$OUT is not a folder of this harness; nothing made, nothing removed"; exit 2 ;;
  tools/jvm-harness/out-?*) ;;
  *) echo "refused: OUT=$OUT does not begin with tools/jvm-harness/out-; nothing made, nothing removed"; exit 2 ;;
esac
trap 'case "$OUT" in *..*) ;; tools/jvm-harness/out-?*) rm -rf -- "$OUT" ;; esac' EXIT
mkdir -p "$OUT"
W=app/src/main/java/cc/joycreator/watch
javac -nowarn -encoding UTF-8 -d "$OUT" $W/Movement.java $W/StartStop.java $W/Thing.java $W/Watcher.java app/src/androidTest/java/cc/joycreator/watch/WatchScenes.java tools/jvm-harness/watch/WatchTest.java || exit 1
java -cp "$OUT" WatchTest
