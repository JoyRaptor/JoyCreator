#!/usr/bin/env bash
# "Start a project" from shared files: pictures and clips on the main strip, sounds on the sound lane.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-sharedstart
rm -rf "$OUT"; mkdir -p "$OUT"
A=app/src/main/java/com/fadcam
javac -nowarn -encoding UTF-8 -d "$OUT" "$A/joyfolder/studio/SharedStart.java" tools/jvm-harness/SharedStartTest.java || exit 1
java -cp "$OUT" SharedStartTest || exit 1
if grep -q "firstVideo" "$A/joyfolder/studio/ShareInActivity.java"; then
  echo "FAIL: only a shared video can start a project"; exit 1
fi
grep -q "EXTRA_START_SHARED" "$A/joyfolder/studio/ShareInActivity.java" || { echo "FAIL: the share card does not start a project from its files"; exit 1; }
grep -q "SharedStart.plan" "$A/ui/faditor/FaditorEditorActivity.java" || { echo "FAIL: the editor does not build the shared project"; exit 1; }
echo "ok   any shared picture, clip or sound can start a project"
