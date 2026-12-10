#!/usr/bin/env bash
# TabPreviewTest - STU-TAB-PREVIEW: the tablet sideways opened Studio with no picture (the opening cover sat in the
# editor column and never dropped for a project that starts on a picture).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tabpreview
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/TabPreviewTest.java || exit 1
[ -f "$OUT/TabPreviewTest.class" ] || { echo "no class file: the compile did not run"; exit 1; }
java -cp "$OUT" TabPreviewTest
