#!/usr/bin/env bash
# PuppetDrawerPeekTest: the Puppet tab opens short in landscape so the picture stays tappable. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-puppetdrawerpeek
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/tools/PuppetDrawerPeek.java tools/jvm-harness/PuppetDrawerPeekTest.java || exit 1
java -cp "$OUT" PuppetDrawerPeekTest
