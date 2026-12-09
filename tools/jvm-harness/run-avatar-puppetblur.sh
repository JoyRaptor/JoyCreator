#!/usr/bin/env bash
# PuppetBlurTest (W1-P055): when the puppet is blurred and by how much. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-puppetblur.sh
# Negative controls: each fault below is planted into a copy of PuppetBlur and the test must FAIL.
set -u
cd "$(dirname "$0")/../.." || exit 1
SRC=app/src/main/java/cc/joycreator/avatar/draw/PuppetBlur.java
OUT=tools/jvm-harness/out-avatar-puppetblur

run_one() {   # <out> <source file>
  rm -rf "$1"; mkdir -p "$1"
  javac -nowarn -encoding UTF-8 -d "$1" "$2" tools/jvm-harness/PuppetBlurTest.java || return 3
  java -cp "$1" PuppetBlurTest
}

bad=0
for fault in off rest shed order back nolen speed; do
  case "$fault" in
    off)   pat='s/if (!on || /if (/' ;;
    rest)  pat='s/if (!(moved > START_PX)) return NONE;//' ;;
    shed)  pat='s/dtSeconds > SLOW_FRAME_S ? 1 : MAX_GHOSTS/MAX_GHOSTS/' ;;
    order) pat='s|(float) (n - k + 1) / n|(float) k / n|' ;;
    back)  pat='s/(prev\[i\] - cur\[i\])/(cur[i] - prev[i])/' ;;
    nolen) pat='s/ || prev.length != cur.length//' ;;
    speed) pat='s/return best \* Math.abs(scale);/return best;/' ;;
  esac
  mkdir -p "$OUT-fault/cc/joycreator/avatar/draw"
  sed "$pat" "$SRC" > "$OUT-fault/cc/joycreator/avatar/draw/PuppetBlur.java"
  if cmp -s "$SRC" "$OUT-fault/cc/joycreator/avatar/draw/PuppetBlur.java"; then echo "fault $fault planted nothing"; bad=1; continue; fi
  run_one "$OUT-fault/classes" "$OUT-fault/cc/joycreator/avatar/draw/PuppetBlur.java" > "$OUT-fault.log" 2>&1
  rc=$?
  if [ $rc -eq 0 ]; then echo "Negative control passed unexpectedly: $fault"; bad=1
  elif [ $rc -ne 1 ]; then echo "Negative control did not build: $fault"; cat "$OUT-fault.log"; bad=1
  else echo "Negative control rejected: $fault ($(grep -m1 '^FAIL' "$OUT-fault.log" || echo 'exception'))"; fi
  rm -rf "$OUT-fault"
done
rm -f "$OUT-fault.log"
run_one "$OUT" "$SRC" || exit 1
exit $bad
