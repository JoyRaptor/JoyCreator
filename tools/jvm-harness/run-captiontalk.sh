#!/usr/bin/env bash
# CaptionLongTalkTest: captions on a three-hour talk (the word at a moment, the size that fits them all).
#   bash tools/jvm-harness/run-captiontalk.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi

# P107: Studio project storage reaches the folder code, which needs the Android classes to compile.
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-captiontalk
rm -rf "$OUT"; mkdir -p "$OUT"

# @argfile, not a bare -cp — see run-textstyle.sh for why (MSYS mangles a semicolon classpath).
ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s;%s"\n' "$GSON" "$ANDROID_JAR";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/CaptionLongTalkTest.java || exit 1
[ -f "$OUT/CaptionLongTalkTest.class" ] || { echo "no CaptionLongTalkTest class — the compile did not run"; exit 1; }
java @"$RUNARGS" CaptionLongTalkTest
