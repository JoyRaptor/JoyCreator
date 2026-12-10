#!/usr/bin/env bash
# PartReturnSwapTest: AVA-k, a part sent to JoyBrush and back (token, PNG checks, the swap, one undo step). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-partreturn.sh            # the checks
#         bash tools/jvm-harness/run-avatar-partreturn.sh --proof    # plant each fault, expect a FAIL for every one
set -u
cd "$(dirname "$0")/../.." || exit 1

if [ "${1:-}" = "--proof" ]; then
  exec python -B tools/jvm-harness/avatar_partreturn_plants.py
fi

OUT=${PARTRETURN_OUT:-tools/jvm-harness/out-avatar-partreturn}
I=app/src/main/java/cc/joycreator/avatar/intake
PL=${PARTRETURN_PLANT_DIR:-}
S=$I/PartReturnSwap.java
P=$I/PngPeek.java
[ -n "$PL" ] && [ -f "$PL/PartReturnSwap.java" ] && S=$PL/PartReturnSwap.java
[ -n "$PL" ] && [ -f "$PL/PngPeek.java" ] && P=$PL/PngPeek.java
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/android/util/Log.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/ui/RoomEdit.java \
  "$P" "$S" \
  tools/jvm-harness/PartReturnSwapTest.java || exit 2
java -Djava.awt.headless=true -cp "$OUT" PartReturnSwapTest
