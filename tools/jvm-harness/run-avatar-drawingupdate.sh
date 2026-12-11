#!/usr/bin/env bash
# DrawingUpdateTest: AVA-v, the same JoyBrush drawing sent again updates the character made from it (pictures only).
# Then each planted fault must make it fail. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-drawingupdate.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-drawingupdate
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/android/util/Log.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterOpen.java \
  app/src/main/java/cc/joycreator/avatar/intake/WholeDrawing.java \
  app/src/main/java/cc/joycreator/avatar/solve/J.java \
  app/src/main/java/cc/joycreator/avatar/solve/Signals.java \
  app/src/main/java/cc/joycreator/avatar/ui/SignalMap.java \
  app/src/main/java/cc/joycreator/avatar/intake/BoardDrawings.java \
  app/src/main/java/cc/joycreator/avatar/intake/JoyBrushDoor.java \
  app/src/main/java/cc/joycreator/avatar/intake/DrawingUpdate.java \
  tools/jvm-harness/DrawingUpdateTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" DrawingUpdateTest || exit 1
caught=0
for f in rebuild pins sameslot; do
  if java -Djava.awt.headless=true -Dfault=$f -cp "$OUT" DrawingUpdateTest > /dev/null; then echo "MISSED planted fault: $f"; else caught=$((caught+1)); fi
done
echo "planted faults caught: $caught of 3"
[ "$caught" -eq 3 ] || exit 1
echo "ALL PASS"
