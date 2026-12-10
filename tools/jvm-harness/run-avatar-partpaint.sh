#!/usr/bin/env bash
# PartPaintTest: AVA-k, a part painted in JoyBrush and back (which picture, back in place as one undo step, a gone part kept as
# a new part, the waiting folder). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-partpaint.sh           # the checks
#         bash tools/jvm-harness/run-avatar-partpaint.sh --proof   # plant each fault, expect a FAIL for every one
set -u
cd "$(dirname "$0")/../.." || exit 1

if [ "${1:-}" = "--proof" ]; then
  exec python -B tools/jvm-harness/avatar_partpaint_plants.py
fi

OUT=${PARTPAINT_OUT:-tools/jvm-harness/out-avatar-partpaint}
PLANT=${PARTPAINT_PLANT_DIR:-}
rm -rf "$OUT"; mkdir -p "$OUT"

# a planted copy (avatar_partpaint_plants.py) wins over the real file
src() { if [ -n "$PLANT" ] && [ -f "$PLANT/$1" ]; then echo "$PLANT/$1"; else echo "app/src/main/java/$1"; fi; }

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  "$(src cc/joycreator/avatar/file/Js.java)" \
  "$(src cc/joycreator/avatar/file/CharacterFile.java)" \
  "$(src cc/joycreator/avatar/file/PartOps.java)" \
  "$(src cc/joycreator/avatar/file/LooseCharacter.java)" \
  "$(src cc/joycreator/avatar/file/NewAvatar.java)" \
  "$(src cc/joycreator/avatar/intake/PartPaint.java)" \
  "$(src cc/joycreator/avatar/intake/PartPaintQueue.java)" \
  tools/jvm-harness/PartPaintTest.java || exit 2
# the rules stay harness-runnable: no Android in them
if grep -lE "^import android\." app/src/main/java/cc/joycreator/avatar/intake/PartPaint{,Queue}.java; then
  echo "FAIL  an Android import leaked into the part-paint rules"; exit 1
fi
java -Djava.awt.headless=true -cp "$OUT" PartPaintTest
