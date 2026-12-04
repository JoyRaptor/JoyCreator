#!/usr/bin/env bash
set -e
here="$(cd "$(dirname "$0")" && pwd)"; repo="$here/../../.."
src="$repo/app/src/main/java/com/fadcam/ui/faditor/markers"
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
javac -d "$out" "$here/ChipPlaceChecks.java" "$src/ChipPlace.java"
java -cp "$out" com.fadcam.ui.faditor.markers.ChipPlaceChecks
grep -q "ChipPlace.bottomMargin(" "$repo/app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java" || { echo "FAIL: the editor does not place the marks chip with ChipPlace"; exit 1; }
