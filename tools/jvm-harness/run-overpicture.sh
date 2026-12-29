#!/usr/bin/env bash
# "Over the picture" (FR1-tools): the four saved choices keep their file and names, each changes only itself, a row
# without its sensor has no dead box, and a held finger means them only where they are drawn. Plain javac.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-overpicture
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/overpicture-stubs/android/content/Context.java \
  tools/jvm-harness/stubs/android/content/SharedPreferences.java \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  app/src/main/java/com/fadcam/gadgets/GadgetPrefs.java \
  app/src/main/java/cc/joycreator/over/OverRule.java \
  tools/jvm-harness/OverPictureTest.java || exit 1
java -cp "$OUT" OverPictureTest
