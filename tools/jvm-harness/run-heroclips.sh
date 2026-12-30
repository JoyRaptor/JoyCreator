#!/usr/bin/env bash
# HERO-1 (12-05): the lobby hero's sharp clips: file naming, fallbacks, clip size and the Studio moment picker.
# Plain javac, no Gradle, no Android. See HeroClipsTest.java.
# Usage:  bash tools/jvm-harness/run-heroclips.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-heroclips.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  studiokit/src/main/java/com/fadcam/joyfolder/HeroClipName.java \
  studiokit/src/main/java/com/fadcam/joyfolder/SheetName.java \
  app/src/main/java/com/fadcam/ui/lobby/hero/HeroPick.java \
  app/src/main/java/com/fadcam/ui/lobby/hero/HeroMoments.java \
  app/src/main/java/com/fadcam/ui/lobby/hero/HeroDemo.java \
  app/src/main/java/com/fadcam/ui/lobby/hero/HeroFiles.java \
  app/src/main/java/com/fadcam/ui/lobby/hero/HeroEncoderRule.java \
  tools/jvm-harness/HeroClipsTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/lobby/hero/HeroClipsTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.lobby.hero.HeroClipsTest
