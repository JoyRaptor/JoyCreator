#!/usr/bin/env bash
# AboutLeftoversTest: About shows no FadCam author email, claims or website. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-aboutleftovers
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/AboutContent.java tools/jvm-harness/AboutLeftoversTest.java || exit 1
java -cp "$OUT" AboutLeftoversTest
