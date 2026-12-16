#!/usr/bin/env bash
# STU-5l: a one-frame export builds its covering item on the full export's clock (FrameClampClockTest).
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-frameclamp
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/FrameExportDirective.java \
  tools/jvm-harness/FrameClampClockTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/export/FrameClampClockTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.faditor.export.FrameClampClockTest || exit 1
# STU-8af negative control: the old pass span (to the loop's end) must fail.
if java -cp "$OUT" com.fadcam.ui.faditor.export.FrameClampClockTest --old-span >/dev/null; then
  echo "NEGATIVE CONTROL FAILED: the old loop pass span passed"; exit 1
fi
echo "negative control: the old loop pass span is rejected"
