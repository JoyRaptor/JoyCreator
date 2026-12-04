#!/usr/bin/env bash
# Front and back at once as two files for Studio layers (FOLD-1, SHELL-53): the choosing rules, and the wiring
# in the dual camera recorder and its settings. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-dual-files.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-dualfiles.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
J=app/src/main/java/com/fadcam
javac -nowarn -encoding UTF-8 -d "$OUT" $J/dualcam/SecondCameraPlan.java $J/fadrec/encoding/WebcamSegments.java \
  tools/jvm-harness/dualfiles/DualFilesTest.java || exit 1
java -cp "$OUT" DualFilesTest || exit 1
bad=0
need() { grep -q "$2" "$1" || { echo "FAIL $1 does not $3"; bad=1; }; }
S=$J/dualcam/service/DualCameraRecordingService.java
need $S 'SecondCameraFile.open(' 'write the second camera to its own file'
need $S 'secondFile.start()' 'start it with the recording'
need $S 'secondFile.pause()' 'pause it with the recording'
need $S 'secondFile.resume()' 'resume it with the recording'
need $S 'finishSecondFile()' 'close it at the end'
need $S 'setSecondaryInRecording(false)' 'leave the small picture out of the main file'
need $J/opengl/GLWatermarkRenderer.java 'if (pipInRecording)' 'keep the small picture out of the recording while the preview shows it'
need $J/dualcam/ui/DualCameraSettingsFragment.java 'DualFilesRow.attach(' 'offer the choice'
[ "$bad" = 0 ] && echo "dual files wiring: ok"
exit "$bad"
