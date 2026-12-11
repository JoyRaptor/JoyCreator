#!/usr/bin/env bash
# W1-P007 in the visualizer drawer: a look's knob follows a Studio object, baked to keys in the visualizer's own time.
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-visknobfollow
rm -rf "$OUT"; mkdir -p "$OUT"
G="$GSON"; SEP=":"
command -v cygpath >/dev/null 2>&1 && { G="$(cygpath -w "$GSON")"; SEP=";"; }
javac -nowarn -encoding UTF-8 -cp "$G" -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/VisKnobFollowTest.java || exit 1
java -cp "$OUT${SEP}$G" VisKnobFollowTest || exit 1
grep -q "VisKnobFollow.apply" app/src/main/java/com/fadcam/vislab/studio/VisLabStyleTab.java || { echo "FAIL: the drawer never offers it"; exit 1; }
echo "ok   the visualizer drawer offers it"
