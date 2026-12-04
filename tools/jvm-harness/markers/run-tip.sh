#!/usr/bin/env bash
set -e
here="$(cd "$(dirname "$0")" && pwd)"; repo="$here/../../.."
src="$repo/app/src/main/java/com/fadcam/ui/faditor/markers"
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
javac -d "$out" "$here/MarkTipChecks.java" "$src/MarkerWorkspace.java" "$src/MarkTip.java"
java -cp "$out" com.fadcam.ui.faditor.markers.MarkTipChecks
