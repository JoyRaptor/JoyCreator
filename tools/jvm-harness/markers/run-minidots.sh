#!/usr/bin/env bash
set -e
here="$(cd "$(dirname "$0")" && pwd)"; repo="$here/../../.."
javac -d "$here/out-minidots" "$here/MiniDotsChecks.java" "$repo/app/src/main/java/com/fadcam/ui/faditor/markers/MiniDots.java"
java -cp "$here/out-minidots" com.fadcam.ui.faditor.markers.MiniDotsChecks
grep -q "drawMinimapDots(canvas" "$repo/app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java" || { echo "FAIL: the mini-map does not draw the dots"; exit 1; }
