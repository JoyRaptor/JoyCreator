#!/usr/bin/env bash
# One "Add image" (Generate, Paste, Files); several shared files undo in one press; a shared sound can be undone.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-addimage
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/com/fadcam/ui/faditor

javac -nowarn -encoding UTF-8 -d "$OUT" "$F/AddImageChoice.java" "$F/undo/OneStepInsert.java" tools/jvm-harness/AddImageTest.java || exit 1
java -cp "$OUT" AddImageTest || exit 1
if grep -q "onPastePictureSelected();\|onImageAsNewLayerSelected();" "$F/AddAssetBottomSheet.java"; then
  echo "FAIL: the Add sheet still has separate picture rows"; exit 1
fi
grep -q "onAddImageSelected" "$F/AddAssetBottomSheet.java" || { echo "FAIL: no Add image row"; exit 1; }
echo "ok   the Add sheet has one Add image row"
awk '/private void insertAssetAtPlayhead/,/Determine insert index from playhead/' "$F/FaditorEditorActivity.java" \
  | grep -q "AddAudioClipAction" || { echo "FAIL: a shared or browsed sound is added with no undo step"; exit 1; }
echo "ok   a sound added from share or the asset browser has an undo step"
