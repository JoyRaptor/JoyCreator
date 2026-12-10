#!/usr/bin/env bash
# PuppetBoneTapTest: with Grab, a tap on a bone's shaft is claimed on the DOWN and selects the bone (ANI-a). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-bonetap
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/puppet/PuppetDownRoute.java tools/jvm-harness/PuppetBoneTapTest.java || exit 1
java -cp "$OUT" PuppetBoneTapTest
