#!/usr/bin/env bash
# STU-D5, the same-pixel helpers: the drawer scrim and press time are defined once (ObjectDrawer.Kit), then aliased.
set -u
cd "$(dirname "$0")/../.." || exit 1
D=app/src/main/java/com/fadcam/ui/faditor/tools
n=$(cat "$D/ObjectDrawer.java" "$D/TextOverlayDrawer.java" | grep -c "int SCRIM = Studio.alpha(")
[ "$n" -eq 1 ] || { echo "FAIL: the drawer scrim colour is defined $n times"; exit 1; }
if grep -q "PRESS_MS = 140L" "$D/TextOverlayDrawer.java"; then echo "FAIL: the press time is copied"; exit 1; fi
echo "ALL PASS"
