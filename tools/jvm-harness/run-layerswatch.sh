#!/usr/bin/env bash
# LayerSwatchTest: the colour strip on VisLab layer rows and saved parts. Pure Java + Gson.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -m "$GSON");; esac
OUT=tools/jvm-harness/out-layerswatch
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/vislab/model/LayerSwatch.java \
  tools/jvm-harness/LayerSwatchTest.java || exit 1
java -cp "$OUT$SEP$GSON" LayerSwatchTest
