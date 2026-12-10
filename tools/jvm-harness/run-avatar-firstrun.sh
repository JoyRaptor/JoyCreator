#!/usr/bin/env bash
# FirstRunWalkTest (AVA-i, owner 12-10): the first-run door's rule, Joybot's walk-through (body, face, colours, stop any time),
# the starter set (the seam for AVA-i2) and the three picks on the real Topps and Pip files. Pure Java, no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-firstrun.sh            # the checks
#         bash tools/jvm-harness/run-avatar-firstrun.sh --proof    # plant each fault, expect a FAIL for every one
set -u
cd "$(dirname "$0")/../.." || exit 1

if [ "${1:-}" = "--proof" ]; then
  exec python -B tools/jvm-harness/avatar_firstrun_plants.py
fi

OUT=${FIRSTRUN_OUT:-tools/jvm-harness/out-avatar-firstrun}
F=app/src/main/java/cc/joycreator/avatar/file
PL=${FIRSTRUN_PLANT_DIR:-}
pick() { if [ -n "$PL" ] && [ -f "$PL/$1" ]; then echo "$PL/$1"; else echo "$F/$1"; fi; }
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  $F/Js.java $F/CharacterFile.java $F/FormatCheck.java $F/LooseCharacter.java \
  "$(pick FirstRunRule.java)" "$(pick GuidedWalk.java)" "$(pick StarterSet.java)" "$(pick StarterOps.java)" \
  tools/jvm-harness/FirstRunWalkTest.java || exit 2
java -Djava.awt.headless=true -cp "$OUT" FirstRunWalkTest
