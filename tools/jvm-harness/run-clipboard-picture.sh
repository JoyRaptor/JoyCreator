#!/usr/bin/env bash
# ClipboardPictureRulesTest: which copied item is a picture (Library Paste, Studio Paste picture), off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-clipboard-picture
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/library/ClipboardPictureRules.java \
  tools/jvm-harness/ClipboardPictureRulesTest.java || exit 1
java -cp "$OUT" ClipboardPictureRulesTest
