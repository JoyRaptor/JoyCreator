#!/usr/bin/env bash
# TitleScreen's letters: which pieces a line is cut into (right-to-left and joined scripts, emoji, long lines), how
# fine a piece may be, an emoji's silhouette (the REAL TlRuns and TlShape) + the wiring checks. Plain javac.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tlruns.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
T=app/src/main/java/cc/joycreator/textlab
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $T/TlShape.java $T/TlRuns.java tools/jvm-harness/textlab-runs/cc/joycreator/textlab/TlRunsTest.java || exit 1
java -cp "$OUT" cc.joycreator.textlab.TlRunsTest || exit 1
grep -q 'TlRuns.of(lines' $T/TlGlyphs.java || { echo "FAIL: the letters are not cut by TlRuns"; exit 1; }
grep -q 'TlRuns.pieceEm' $T/TlGlyphs.java || { echo "FAIL: a joined line has no size limit"; exit 1; }
grep -q 'TlRuns.emojiCoverage' $T/TlGlyphs.java || { echo "FAIL: an emoji is a blank again"; exit 1; }
grep -q 'RuntimeException | OutOfMemoryError' $T/TlStage.java || { echo "FAIL: running out of memory on the drawing thread closes the app"; exit 1; }
echo "ok   the letters, the size limit and the emoji are wired"
