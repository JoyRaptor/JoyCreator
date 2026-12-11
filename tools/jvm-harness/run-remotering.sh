#!/usr/bin/env bash
# RemoteRingTest: the Remote ring's three arcs. Pure Java. Fail-first: each planted fault must make the test fail.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/com/fadcam/ui/remote
OUT=tools/jvm-harness/out-remotering
run() {
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1/RemoteRingArcs.java" tools/jvm-harness/remotering/RemoteRingTest.java 2>&1 | grep -v '^Note'
  java -cp "$OUT/cls" RemoteRingTest
}
rm -rf "$OUT"; mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() {
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"; cp $S/RemoteRingArcs.java "$OUT/f/"
  sed -i "$2" "$OUT/f/RemoteRingArcs.java"
  if cmp -s "$S/RemoteRingArcs.java" "$OUT/f/RemoteRingArcs.java"; then echo "FAULT $1: nothing changed"; bad=1; return; fi
  if run "$OUT/f" >/dev/null 2>&1; then echo "FAULT $1: NOT caught"; bad=1; else echo "fault caught: $1"; fi
}
fault "storage drawn as free, not used" 's/float\[\] good = {fill\[0\], 1f - fill\[1\], 1f - fill\[2\]};/float[] good = {fill[0], fill[1], 1f - fill[2]};/'
fault "no clamp" 's/return Math.max(0f, Math.min(1f, v));/return v;/'
fault "NaN not handled" 's/if (Float.isNaN(v)) return 0f;//'
fault "no gap between segments" 's/static final float GAP_DEG = 12f;/static final float GAP_DEG = 0f;/'
fault "segments overlap" 's/-90f + i \* SLOT_DEG/-90f + i * 100f/'
exit $(( REAL != 0 || bad != 0 ))
