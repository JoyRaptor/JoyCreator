#!/usr/bin/env bash
# W1-P041: VisLab Words layer's Word pace knob (VisWordPaceTest) + the renderer and pilot wiring.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-vis-wordpace
rm -rf "$OUT"; mkdir -p "$OUT"
G="$GSON"; SEP=":"
command -v cygpath >/dev/null 2>&1 && { G="$(cygpath -w "$GSON")"; SEP=";"; }
javac -nowarn -encoding UTF-8 -cp "$G" -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/VisWordPaceTest.java || exit 1
java -cp "$OUT${SEP}$G" VisWordPaceTest || exit 1
V=app/src/main/java/com/fadcam/vislab
grep -q 'TypedPace.beat(L.knobs.value(t, "pace"' $V/gl/VisRenderer.java || { echo "FAIL: the phone renderer ignores the pace knob"; exit 1; }
grep -q "layer.p && layer.p.pace" tools/vislab-web/vislab-engine.js || { echo "FAIL: the pilot ignores the pace knob"; exit 1; }
echo "ok   phone renderer and pilot read the pace"
