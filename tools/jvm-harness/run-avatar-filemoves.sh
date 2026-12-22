#!/usr/bin/env bash
# FileMovesTest: a renamed character's or scene's file follows its name (one file, one card), in a real folder on the PC. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-filemoves.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-filemoves
rm -rf "$OUT"; mkdir -p "$OUT/classes"
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi

javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT/classes" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find studiokit/src/main/java/com/fadcam/joyfolder -maxdepth 1 -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/FileMoves.java \
  tools/jvm-harness/FileMovesTest.java || exit 1
# an @argfile: Git Bash spoils a class path with a semicolon in it on the command line (see run-adjust.sh)
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
printf -- '-cp "%s%s%s"\n' "$OUT/classes" "$SEP" "$GSON" > "$OUT/args.txt"
java @"$OUT/args.txt" FileMovesTest "$OUT/folder"
