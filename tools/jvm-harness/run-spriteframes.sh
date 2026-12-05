#!/usr/bin/env bash
# SpriteFrameArgsTest: the frame list Joybot gives author_sprite_animation, off device (owner's 12-03 report).
# Usage: bash tools/jvm-harness/run-spriteframes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the gradle cache"; exit 1; }
SEP=:; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';'; GSON=$(cygpath -w "$GSON");; esac
OUT=tools/jvm-harness/out-spriteframes
rm -rf "$OUT"; mkdir -p "$OUT"
# org.json: the Joybot bench's Android-compatible copy (the harness stub's JSONArray is empty).
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$GSON" \
  -sourcepath "app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  tools/jvm-harness/joybot-bench/shim/org/json/*.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/SpriteFrameArgs.java \
  tools/jvm-harness/SpriteFrameArgsTest.java || exit 1
java -cp "$OUT${SEP}$GSON" SpriteFrameArgsTest
