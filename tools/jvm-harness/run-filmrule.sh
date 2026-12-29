#!/usr/bin/env bash
# FREE-1: whether one of our recorders has the camera (asked by the scanner and the torch). Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-filmrule.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/filming/FilmRule.java \
  tools/jvm-harness/FilmRuleTest.java || exit 1
java -cp "$OUT" FilmRuleTest
