#!/usr/bin/env bash
# A card with pictures and fonts inside it is checked quickly, and as strictly as before, off device: SlidePictureCheckTest.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-slidepictures
rm -rf "$OUT"; mkdir -p "$OUT"
if [ -n "${JAVA_HOME:-}" ]; then JB="$(cd "$JAVA_HOME" && pwd)/bin/"; else JB=""; fi
"${JB}javac" -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/{NonNull,Nullable}.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/{SlideContract,SlideDesigns}.java \
  tools/jvm-harness/SlidePictureCheckTest.java || exit 1
"${JB}java" -cp "$OUT" com.fadcam.ui.faditor.slides.SlidePictureCheckTest
