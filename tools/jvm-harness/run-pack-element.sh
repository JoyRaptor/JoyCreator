#!/usr/bin/env bash
# W1-P038: VisLab elements from Joy packs (read, refuse, namespace, fingerprint, registry overlay, test verdict).
# Pure Java + Gson, against the real types.json and the sample pack in tools/cloud/emulator/assets/vislab_pack_element.
# Usage:  bash tools/jvm-harness/run-pack-element.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-pack-element
rm -rf "$OUT"; mkdir -p "$OUT"
G="$GSON"; SEP=":"
command -v cygpath >/dev/null 2>&1 && { G="$(cygpath -w "$GSON")"; SEP=";"; }
javac -nowarn -encoding UTF-8 -cp "$G" -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/PackElementTest.java || exit 1
java -cp "$OUT${SEP}$G" PackElementTest || exit 1
# The pieces that are Android (GL test, switches in preferences, the editor) are wired where the brief says.
V=app/src/main/java/com/fadcam/vislab
grep -q "PackElements.get(app).reload" $V/room/VisLabSession.java || { echo "FAIL: looks are read before pack elements join the registry"; exit 1; }
grep -q "PackElementShelf.fill" $V/room/KnobPanel.java || { echo "FAIL: no pack elements in + Add a layer"; exit 1; }
grep -q "packs.get(name)" $V/gl/ShaderLib.java || { echo "FAIL: the shader library never finds pack shaders"; exit 1; }
grep -q '"vis-element"' studiokit/src/main/java/com/fadcam/joyfolder/JoyPack.java || { echo "FAIL: vis-element is not a known socket"; exit 1; }
echo "ok   wired: session reads elements first, editor lists them, shader library finds them, socket known"
