#!/usr/bin/env bash
# STU-1td: look pictures from an older look engine are cleared. See OldLookPicturesTest.java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-oldlookpictures
rm -rf "tools/jvm-harness/out-oldlookpictures"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs;app/src/main/java" tools/jvm-harness/OldLookPicturesTest.java || exit 1
java -cp "$OUT" cc.joycreator.textlab.OldLookPicturesTest
