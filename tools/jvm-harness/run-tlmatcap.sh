#!/usr/bin/env bash
# P046: a material from a photo of a shiny ball (TlMatcapTest) + the renderer, room and export wiring.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tlmatcap
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/textlab/TlMatcap.java tools/jvm-harness/cc/joycreator/textlab/TlMatcapTest.java || exit 1
java -cp "$OUT" cc.joycreator.textlab.TlMatcapTest || exit 1
T=app/src/main/java/cc/joycreator/textlab
grep -q 'TlMatcap.sphere(' $T/TextLabRenderer.java || { echo "FAIL: the renderer never makes a sphere from a photo"; exit 1; }
grep -q 'matcapTex()' $T/TextLabRenderer.java || { echo "FAIL: the looks do not read the photo's sphere"; exit 1; }
grep -q 'PICK_MATERIAL' $T/TextLabActivity.java || { echo "FAIL: the room cannot pick a material photo"; exit 1; }
grep -q 'TlMatcap.KEY' $T/LookExport.java || { echo "FAIL: the export ignores the material photo"; exit 1; }
echo "ok   renderer, room and export use the material photo"
