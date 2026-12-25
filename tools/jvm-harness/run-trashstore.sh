#!/usr/bin/env bash
# REB-TRASH: the rewritten app Trash store (utils/TrashStore) against a Trash the old app wrote.
# Plain javac; gson from the Gradle cache; android.jar only so Constants compiles (TrashItem reads one
# of its compile-time names, nothing Android loads at run time).
# Usage: bash tools/jvm-harness/run-trashstore.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | grep -v -e sources -e javadoc | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar"; exit 1; fi
OUT=tools/jvm-harness/out-trashstore
rm -rf "$OUT"; mkdir -p "$OUT"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; *) SEP=':';; esac
ARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT"; printf -- '-cp "%s%s%s"\n' "$GSON" "$SEP" "$ANDROID_JAR"; printf -- '-sourcepath "app/src/main/java%sstudiokit/src/main/java%stools/jvm-harness/stubs"
' "$SEP" "$SEP"; echo "-implicit:class"; } > "$ARGS"
javac @"$ARGS" app/src/main/java/com/fadcam/Constants.java app/src/main/java/com/fadcam/model/TrashItem.java \
  app/src/main/java/com/fadcam/utils/TrashStore.java tools/jvm-harness/TrashStoreTest.java || exit 1
RUNARGS=$(mktemp)
printf -- '-cp "%s%s%s"
' "$OUT" "$SEP" "$GSON" > "$RUNARGS"
java @"$RUNARGS" TrashStoreTest
