#!/usr/bin/env bash
# MusicScape on a cold start: looks made or changed while the folder is still being read are neither replaced nor
# dropped (the REAL LooksTakeIn and VisScene) + the wiring checks. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1 | sed 's|^/c/|C:/|')
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-lookstakein.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
R=app/src/main/java/com/fadcam/vislab
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$GSON" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $R/model/VisScene.java $R/room/LooksTakeIn.java \
  tools/jvm-harness/vislab-home/com/fadcam/vislab/room/LooksTakeInTest.java || exit 1
# An @argfile, as the other runners use: the shell rewrites a ';' list given on the command line.
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$OUT/args.txt"
java @"$OUT/args.txt" com.fadcam.vislab.room.LooksTakeInTest || exit 1
grep -q 'new LooksTakeIn(' $R/room/VisLabSession.java || { echo "FAIL: the session takes the folder in some other way"; exit 1; }
grep -q 'ahead.put(' $R/room/VisLabSession.java || { echo "FAIL: a look read ahead is not remembered as it was read"; exit 1; }
echo "ok   the session uses it"
