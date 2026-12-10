#!/usr/bin/env bash
# UndoReopenTest -- STU-UNDO-a (Note 9, 12-10): undo and redo across reopening a project, through
# the REAL ProjectStorage, UndoManager and UndoHistorySidecar on a temporary folder. A clip project
# gets a text, is reopened, undone once (only the text goes), reopened (Redo still offers it),
# redone and reopened again; plus the phone's own case, a history saved by an earlier build.
#
# Classpath archaeology and stubs are run-workloss.sh's.
# Usage:  bash tools/jvm-harness/run-undoreopen.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-undoreopen
rm -rf "$OUT"; mkdir -p "$OUT"

SRC="${UNDOREOPEN_SRC:+$UNDOREOPEN_SRC;}tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  printf -- '-sourcepath "%s"\n' "$SRC"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/UndoReopenTest.java || exit 1
[ -f "$OUT/UndoReopenTest.class" ] || { echo "no UndoReopenTest class -- the compile did not run"; exit 1; }

java @"$RUNARGS" UndoReopenTest
