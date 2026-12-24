#!/usr/bin/env bash
# MarkdocTest: DOC-1a Markdown engine (parse, layout through a fixed fake measurer, scroll math). Pure Java.
# MarkdocHardTest: long, broken, very wide, and with pictures that are not there.
# DocLookTest: DOC-1 A1/E1 looks, Obsidian theme files, strips, outline, scrubber (TEXT-1).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-markdoc
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" studiokit/src/main/java/com/fadcam/markdoc/*.java tools/jvm-harness/MarkdocTest.java tools/jvm-harness/MarkdocHardTest.java tools/jvm-harness/DocLookTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" MarkdocTest || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" MarkdocHardTest || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" DocLookTest
