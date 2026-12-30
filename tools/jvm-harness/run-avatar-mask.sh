#!/usr/bin/env bash
# FACE-2: making the face mask on the phone (MaskModel, MaskPoses; MaskDrive.raw for Make the face), then phone/pilot parity (needs node). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-mask.sh
#         MASK_PLANT_DIR=<dir with planted copies> bash tools/jvm-harness/run-avatar-mask.sh   (mask_plants.py uses this)
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=${MASK_OUT:-tools/jvm-harness/out-avatar-mask}
rm -rf "$OUT"; mkdir -p "$OUT"
SRC="app/src/main/java/cc/joycreator/avatar"
MM="$SRC/face/MaskModel.java"; MPZ="$SRC/face/MaskPoses.java"
if [ -n "${MASK_PLANT_DIR:-}" ]; then
  [ -f "$MASK_PLANT_DIR/MaskModel.java" ] && MM="$MASK_PLANT_DIR/MaskModel.java"
  [ -f "$MASK_PLANT_DIR/MaskPoses.java" ] && MPZ="$MASK_PLANT_DIR/MaskPoses.java"
fi
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  "$SRC/file/Js.java" "$SRC/file/Marks.java" "$MM" "$MPZ" "$SRC/face/MaskDrive.java" tools/jvm-harness/MaskModelTest.java || exit 2
java -cp "$OUT" MaskModelTest "$OUT/mask_parity.json"; RC=$?
if command -v node >/dev/null 2>&1; then
  node tools/jvm-harness/mask_parity.mjs "$OUT/mask_parity.json" || RC=1
else
  echo "NOT RUN: the phone against the pilot: no node on this machine"
fi
exit $RC
