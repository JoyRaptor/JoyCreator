#!/usr/bin/env bash
# A take that waits for movement: what makes it begin and what does not, over drawn scenes. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-watch.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-watch.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
W=app/src/main/java/cc/joycreator/watch
javac -nowarn -encoding UTF-8 -d "$OUT" $W/Movement.java $W/StartStop.java $W/Thing.java $W/Watcher.java app/src/androidTest/java/cc/joycreator/watch/WatchScenes.java tools/jvm-harness/watch/WatchTest.java || exit 1
java -cp "$OUT" WatchTest
