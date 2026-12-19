#!/usr/bin/env bash
# PTK-r (owner 12-18): quick edits as a recipe on the original; one cached render per source under a budget;
# exports refused when they would leave the phone nearly full.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-recipeedit.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 --release 11 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/com/fadcam/ui/player/edit/EditStack.java \
  app/src/main/java/com/fadcam/ui/player/edit/RenderCache.java \
  app/src/main/java/com/fadcam/ui/player/edit/SpaceCheck.java \
  tools/jvm-harness/RecipeEditTest.java || exit 1
java -cp "$OUT" RecipeEditTest
