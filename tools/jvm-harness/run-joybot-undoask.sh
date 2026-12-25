#!/usr/bin/env bash
# JoybotUndoAskTest: "undo that" takes Joybot's own change at once and asks before the person's. Pure Java.
# Usage:  bash tools/jvm-harness/run-joybot-undoask.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joybot-undoask
rm -rf "$OUT"; mkdir -p "$OUT"
AI=app/src/main/java/com/fadcam/ui/faditor/ai
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $AI/joybot/his/WhoseStep.java $AI/joybot/his/UndoAsk.java $AI/actions/JoyBrushMine.java \
  tools/jvm-harness/JoybotUndoAskTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.ai.actions.JoybotUndoAskTest
