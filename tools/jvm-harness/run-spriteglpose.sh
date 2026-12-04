#!/usr/bin/env bash
# A sprite inside the GL preview: pose, mirror and corner pin match the export; every route uses the one pose.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-spriteglpose
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/compositor

javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC/SpriteGlPose.java" tools/jvm-harness/SpriteGlPoseTest.java || exit 1
java -cp "$OUT" SpriteGlPoseTest || exit 1

# Both sprite routes of the live preview (bent quad and plain cell) must build the quad from SpriteGlPose.
n=$(grep -c "SpriteGlPose\.of(" "$SRC/FxLivePreviewController.java")
if [ "$n" -lt 2 ]; then echo "FAIL: only $n sprite route(s) in FxLivePreviewController use SpriteGlPose"; exit 1; fi
echo "ok   both sprite routes use the shared pose"
