#!/usr/bin/env bash
# The caption eye is undoable, for one clip and for all.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-captionhide
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/com/fadcam/ui/faditor

javac -nowarn -encoding UTF-8 -d "$OUT" "$F/captions/CaptionHideStep.java" tools/jvm-harness/CaptionHideStepTest.java || exit 1
java -cp "$OUT" CaptionHideStepTest || exit 1
# No path in the editor may hide captions without a step: the only direct "off" calls live in the hide-all/eye helper
# or inside an undo action.
if awk '/hideChip.setOnClickListener/,/hideChip.setOnLongClickListener/' "$F/FaditorEditorActivity.java" | grep -q "setCaptionsEnabled(false)"; then
  echo "FAIL: the caption eye still switches captions off with no undo step"; exit 1
fi
echo "ok   the caption eye goes through the undoable step"
