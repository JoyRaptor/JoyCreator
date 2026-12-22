#!/usr/bin/env bash
# DOOR-4: Studio -> JoyBrush -> Studio. "Paint on this frame in JoyBrush" in Add image; the drawing comes back into the
# same project, into the editor that is already open (not a second one on top that could save over it).
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-paintroundtrip
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/com/fadcam/ui/faditor
JB=joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android
fail=0
need() { if grep -q "$2" "$1"; then echo "ok   $3"; else echo "FAIL $3"; fail=1; fi; }

javac -nowarn -encoding UTF-8 -d "$OUT" "$F/sprite/BoardReturn.java" tools/jvm-harness/BoardReturnTest.java || exit 1
java -cp "$OUT" BoardReturnTest || fail=1
# The app's own paper rule, run (jb-android's StudioReturnPaperTest looks at the exported pixels).
javac -nowarn -encoding UTF-8 -d "$OUT" joybrush-android/src/main/java/cc/joycreator/joybrush/android/handoff/StudioPaper.java tools/jvm-harness/StudioPaperTest.java || exit 1
java -cp "$OUT" StudioPaperTest || fail=1

need "$F/AddImageSheet.java" "onPaintFrameSelected()" "the Add image sheet has the Paint on this frame row"
need "$F/AddAssetBottomSheet.java" "default void onPaintFrameSelected" "the sheet's callback has a Paint on this frame step"
need "$F/FaditorEditorActivity.java" "public void onPaintFrameSelected" "Studio's editor answers Paint on this frame"
need "$F/FaditorEditorActivity.java" "StudioFramePaint.start" "the editor hands the frame to the round trip"
need "$F/FaditorEditorActivity.java" "protected void onNewIntent" "the open editor takes the drawing back (no second editor on top)"
need "$F/sprite/JoyBrushBoardImportActivity.java" "BoardReturn.target" "the receiver goes straight back into the project it came from"
need "$F/sprite/JoyBrushBoardImportActivity.java" "FLAG_ACTIVITY_CLEAR_TOP" "going back brings the open editor forward"
need "$JB/JoyBrushActivity.kt" "StudioReturn.EXTRA_PROJECT" "JoyBrush carries the Studio project it came from"
# What Back to Studio does, whatever its layout: only that function, on one line, so a reworded call still passes.
SEND=$(sed -n '/fun startSendToStudio(/,/^    }/p' "$JB/JoyBrushActivity.kt" | tr -d '\r' | tr '\n' ' ')
sends() { if printf '%s' "$SEND" | grep -Eq "$1"; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }
sends 'PngTarget\([^,]+, *page *,.*toStudio *= *true' "Back to Studio sends exactly the frame's page, so it lines up over the picture"
sends 'StudioPaper\.under\( *paper *, *studioItem *\)' "Back to Studio asks the paper rule about the picture it goes back to"
need "$JB/handoff/StudioReturn.kt" "joybrush_board_return_project" "the way back has one name for the project"
exit $fail
