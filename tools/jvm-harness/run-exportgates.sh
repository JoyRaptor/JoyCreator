#!/usr/bin/env bash
# Three checks from November's audit: an adjustment runs only over its own stretch of an export, a title goes to the export as a
# texture, and a still visualiser asks for no redraws. On no list until 12-29. (r4_title_pixels.py needs a graphics card: see
# tasks/TESTS_THAT_RUN_NOWHERE.md.)
set -u
cd "$(dirname "$0")/../.." || exit 1
PY=python; "$PY" -c "import sys" >/dev/null 2>&1 || PY=python3
bad=0
for t in r4_adjustment_span r4_title_transfer r4_vis_idle; do
  "$PY" -B tools/jvm-harness/$t.py || { echo "FAIL $t"; bad=$((bad+1)); }
done
echo "$((3-bad)) of 3 checks passed, $bad failed"
[ "$bad" = 0 ]
