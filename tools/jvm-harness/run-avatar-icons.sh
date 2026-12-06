#!/usr/bin/env bash
# RoomIconsTest: the pilot's line icons as the phone's av_ic_* vector drawables, and RoomChip's icon (parity item 16). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-icons.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-icons
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/RoomIconsTest.java || exit 1
java -cp "$OUT" RoomIconsTest
