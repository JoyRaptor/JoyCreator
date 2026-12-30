#!/usr/bin/env bash
# SpriteLabPostTest: post-ship ideas P057 (the picked clip plays at a size you can judge: frame rule and speed),
# P058 (onion-skin anchor rules + saved with the sheet) and P061 (undo history saved beside the project). Pure Java.
# Usage:  bash tools/jvm-harness/run-spritelab-post.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-spritelab-post
rm -rf "$OUT"; mkdir -p "$OUT"
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
S=app/src/main/java/com/fadcam/ui/faditor/sprite
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; *) SEP=":";; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  $S/SpriteSheet.java $S/SequenceTiming.java $S/ClipPlayback.java $S/OnionAnchor.java $S/UndoStore.java $S/UndoFile.java tools/jvm-harness/undofile/UndoFileTestDoor.java \
  tools/jvm-harness/SpriteLabPostTest.java || exit 1
[ -f "$OUT/SpriteLabPostTest.class" ] || { echo "no class file - the compile did not run"; exit 1; }
MSYS2_ARG_CONV_EXCL="*" java -cp "$OUT$SEP$GSON" SpriteLabPostTest   # (Git Bash rewrites a list with a drive letter in it)
