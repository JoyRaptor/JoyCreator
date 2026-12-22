#!/usr/bin/env bash
# DR3-c: a Joy Creator folder picked through Android's Documents shortcut ("home:") is phone storage. Pure Java, no Gradle.
# Also fails when a file turns storage ids into paths or volumes by itself instead of through StorageIds.
# Usage:  bash tools/jvm-harness/run-storageids.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-storageids.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
javac -nowarn -encoding UTF-8 -cp "$GSON" -sourcepath studiokit/src/main/java -d "$OUT" \
  tools/jvm-harness/storageids/StorageIdsTest.java || exit 1
java -cp "$OUT$SEP$GSON" StorageIdsTest || exit 1
MISS=$(grep -rlE '"primary"\.equals|equals\("primary"\)|startsWith\("primary:' app/src/main/java studiokit/src/main/java --include=*.java \
  | xargs grep -L 'StorageIds')
if [ -z "$MISS" ]; then echo "PASS every file that reads a storage id goes through StorageIds"
else echo "FAIL these read storage ids by themselves: $MISS"; exit 1; fi
