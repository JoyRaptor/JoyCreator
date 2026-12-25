#!/usr/bin/env bash
# AboutLibrariesTest: every library About names from the ffmpeg kit is in the kit and has its licence text in the app.
#   bash tools/jvm-harness/run-aboutlibraries.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-aboutlibraries
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/AboutLibrariesTest.java \
    app/src/main/java/com/fadcam/ui/about/NoticeText.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" AboutLibrariesTest
