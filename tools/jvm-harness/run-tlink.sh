#!/usr/bin/env bash
# TX-k: a drawing as the letters (TlInkTest) + the renderer, room and export wiring.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tlink
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/textlab/TlInk.java tools/jvm-harness/cc/joycreator/textlab/TlInkTest.java || exit 1
java -cp "$OUT" cc.joycreator.textlab.TlInkTest || exit 1
T=app/src/main/java/cc/joycreator/textlab
grep -q 'glyphs.layoutInk(' $T/TextLabRenderer.java || { echo "FAIL: the renderer never lays out a drawing"; exit 1; }
grep -q 'TlInk.fit(' $T/TlGlyphs.java || { echo "FAIL: TlGlyphs does not make a drawing's piece"; exit 1; }
grep -q 'PICK_INK' $T/TextLabActivity.java || { echo "FAIL: the room cannot pick a drawing"; exit 1; }
grep -q 'TlInk.KEY' $T/LookExport.java || { echo "FAIL: the export ignores the drawing"; exit 1; }
echo "ok   renderer, room and export use the drawing"
