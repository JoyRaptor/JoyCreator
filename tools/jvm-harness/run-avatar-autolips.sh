#!/usr/bin/env bash
# AutoLipsTest: W1-P003 automatic lip sync (which voice a character follows; the plan that keeps following it).
# Pure Java plus the PC stand-in for org.json; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-autolips.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-autolips
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/perform/Take.java \
  app/src/main/java/cc/joycreator/avatar/perform/PoseKeys.java \
  app/src/main/java/cc/joycreator/avatar/perform/Moods.java \
  app/src/main/java/cc/joycreator/avatar/studio/TakeClock.java \
  app/src/main/java/cc/joycreator/avatar/studio/Acting.java \
  app/src/main/java/cc/joycreator/avatar/studio/AutoLips.java \
  tools/jvm-harness/AutoLipsTest.java || exit 1
[ -f "$OUT/AutoLipsTest.class" ] || { echo "no AutoLipsTest class — the compile did not run"; exit 1; }
java -cp "$OUT" AutoLipsTest
