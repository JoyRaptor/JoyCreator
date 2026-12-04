#!/usr/bin/env bash
# AppIconChoicesTest: launcher-icon pickers drop FadCam's upstream joke/brand icons. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-appiconchoices
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=""; [ -f app/src/main/java/com/fadcam/ui/AppIconChoices.java ] && SRC=app/src/main/java/com/fadcam/ui/AppIconChoices.java
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/AppIconChoicesTest.java || exit 1
java -cp "$OUT" AppIconChoicesTest
