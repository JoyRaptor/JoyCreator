#!/usr/bin/env bash
# FootageTrailPlanTest -- STU-7 video trails: which earlier frames a long trail on filmed video
# sums, with what weights (the one plan the preview and the export both draw).
# Usage: bash tools/jvm-harness/run-footagetrail.sh
# Negative controls: each fault below is planted into a copy of the source and must FAIL the test.
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

PLAN=com/fadcam/ui/faditor/motion/FootageTrailPlan.java
SRC=studiokit/src/main/java

run_one() {  # <out dir> [fault]
  local out=$1 fault=${2:-} src=$SRC
  rm -rf "$out"; mkdir -p "$out"
  if [ -n "$fault" ]; then
    local pat
    case "$fault" in
      nofade)    pat='s/: c.fadeWeight((mid - openUs) \/ (centerUs - openUs)) \* inside;/: inside;/' ;;
      noseek)    pat='s/if (t >= newer || t < window.firstValidUs()) break;/if (t < window.firstValidUs()) break;/' ;;
      nocap)     pat='s/if (times.size() - 1 >= capacity) { capped = true; break; }//' ;;
      nomix)     pat='s/double mix = c.mixPercent() \/ 100.0;/double mix = 1.0;/' ;;
      copysmear) pat='s/if (c.look() != MotionShutter.Look.COPIES) {/if (true) {/' ;;
      nocover)   pat='s/c.fadeWeight((mid - openUs) \/ (centerUs - openUs)) \* inside;/c.fadeWeight((mid - openUs) \/ (centerUs - openUs));/' ;;
      empty)     pat='s/if (taps.isEmpty()) return sharpOnly();//;s/double start = Math.max(from, t - coverUs(times, age, historyUs, periodUs));/double start = t - coverUs(times, age, historyUs, periodUs);/;s/smear\[age\] = inside <= 0 ? 0/smear[age] = start < from ? 0/' ;;
      gapends)   pat='s/return priorUs == Long.MIN_VALUE || currentUs > priorUs;/return priorUs == Long.MIN_VALUE || (currentUs > priorUs \&\& currentUs - priorUs <= 100_000L);/' ;;
      nofence)   pat='s/double from = Math.max(openUs, window.openUs());/double from = openUs;/;s/ || t < window.firstValidUs()//' ;;
      *) echo "unknown fault $fault"; return 2 ;;
    esac
    src="$out/src"
    mkdir -p "$src/$(dirname $PLAN)"
    cp -r "$SRC/com" "$src/" 2>/dev/null
    sed "$pat" "$SRC/$PLAN" > "$src/$PLAN"
    if cmp -s "$SRC/$PLAN" "$src/$PLAN"; then echo "fault $fault did not plant"; return 2; fi
  fi
  javac -nowarn -encoding UTF-8 -d "$out" -cp "$ANDROID_JAR" -sourcepath "tools/jvm-harness/stubs;$src"\
    tools/jvm-harness/motion/FootageTrailPlanTest.java "$src/$PLAN" || return 3
  java -cp "$out;$ANDROID_JAR" FootageTrailPlanTest
}

OUT=tools/jvm-harness/out-footagetrail
run_one "$OUT" || { echo "FAIL FootageTrailPlanTest"; exit 1; }
for f in nofade noseek nocap nomix copysmear nofence nocover gapends empty; do
  if run_one "$OUT-$f" "$f" > "$OUT-$f.log" 2>&1; then
    echo "NEGATIVE CONTROL PASSED (should fail): $f"; exit 1
  fi
  code=$?
  if [ $code -eq 2 ] || [ $code -eq 3 ]; then cat "$OUT-$f.log"; echo "fault $f did not run"; exit 1; fi
  echo "Negative control rejected: $f ($(grep -m1 AssertionError "$OUT-$f.log" | sed 's/.*AssertionError: //'))"
done
rm -rf "$OUT"*
echo "PASS footagetrail"
