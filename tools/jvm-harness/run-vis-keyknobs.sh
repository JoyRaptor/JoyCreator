#!/usr/bin/env bash
# VisLab: a look's own key knobs in Studio, against the real types.json and built-in looks. Pure Java + Gson.
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-vis-keyknobs
rm -rf "$OUT"; mkdir -p "$OUT"
G="$GSON"; SEP=":"
command -v cygpath >/dev/null 2>&1 && { G="$(cygpath -w "$GSON")"; SEP=";"; }
javac -nowarn -encoding UTF-8 -cp "$G" -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/VisKeyKnobsTest.java || exit 1
java -cp "$OUT${SEP}$G" VisKeyKnobsTest || exit 1
V=app/src/main/java/com/fadcam/vislab
grep -q "KeyKnobs.of" $V/studio/VisLabStyleTab.java || { echo "FAIL: no key knob rows in the drawer"; exit 1; }
grep -q "setKeyKnobs" $V/studio/StudioVis.java || { echo "FAIL: the picture never gets them"; exit 1; }
echo "ok   rows in the drawer, values reach preview and export"
