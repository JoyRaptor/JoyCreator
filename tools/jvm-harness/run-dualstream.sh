#!/usr/bin/env bash
# Dual-stream recording (screen plus webcam file), SHELL-54: the webcam file splits with the screen file, and the
# linked pair trims and splits together. The REAL WebcamSegments and LinkedPairMirror. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-dualstream.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-dualstream.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/fadrec/encoding/WebcamSegments.java \
  app/src/main/java/com/fadcam/ui/faditor/model/LinkedPairMirror.java \
  tools/jvm-harness/dualstream/DualStreamTest.java || exit 1
java -cp "$OUT" DualStreamTest || exit 1
# The wiring: a screen split tells the webcam file, and the editor draws the pair badge on both lanes.
bad=0
need() { grep -q "$2" "$1" || { echo "FAIL $1 does not $3"; bad=1; }; }
need app/src/main/java/com/fadcam/fadrec/services/ScreenRecordingService.java 'rollWebcamSegment(' 'split the webcam file with the screen file'
need app/src/main/java/com/fadcam/fadrec/encoding/WebcamEncoderPipeline.java 'segments.takeAt(' 'change over on a whole picture'
need app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java 'LinkedPairMirror.trim(' 'mirror trims across speeds'
need app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java 'LinkedPairMirror.splitPoint(' 'mirror splits across speeds'
need app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java 'addLinkedPairIds(' 'badge the webcam half'
need app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java 'LinkBadge.draw(' 'badge the screen half'
[ "$bad" = 0 ] && echo "dual-stream wiring: ok"
exit "$bad"
