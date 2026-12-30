#!/usr/bin/env bash
# STU-7 C4a: LanePlan, the true-order draw list and the "legacy already looks the same" test,
# on real Studio timelines. Negative controls must fail first (break-test rule).
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi
M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-lane
rm -rf "$OUT"; mkdir -p "$OUT"
ARGS=$(mktemp); RUNARGS=$(mktemp)
trap 'rm -f "$ARGS" "$RUNARGS"' EXIT
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/lane/LanePlanTest.java tools/jvm-harness/lane/LaneRouteTest.java || exit 1
[ -f "$OUT/LanePlanTest.class" ] && [ -f "$OUT/LaneRouteTest.class" ] || { echo "no class file: the compile did not run"; exit 1; }

expect_failure() {
    local expected=$1; shift
    local log
    if log=$(java @"$RUNARGS" "$@" 2>&1); then
        printf 'Negative control passed unexpectedly: %s\n' "$*" >&2; exit 1
    fi
    if [[ "$log" != *"java.lang.AssertionError: $expected"* ]]; then
        printf 'Negative control failed for the wrong reason: %s\n%s\n' "$*" "$log" >&2; exit 1
    fi
    printf 'Negative control rejected: %s\n' "$expected"
}
expect_failure 'text ordered under the PiP draws under it' LanePlanTest --grouped
expect_failure 'sprite over text differs from legacy' LanePlanTest --rule1-only
expect_failure 'a visualizer moved to the top draws on top' LanePlanTest --viz-always-bottom
expect_failure 'matching lane order cannot certify legacy pixels' LanePlanTest --assume-legacy-pixels
expect_failure 'unsupported producer forces whole-frame preview fallback' LanePlanTest --ignore-preview-domain
expect_failure 'direct authored mesh stays in the True Layer Order plan' LanePlanTest --reject-ordered-mesh
expect_failure 'two PiPs: both draw true order' LaneRouteTest --refuse-two-pips
expect_failure 'a transition elsewhere: preview ordered' LaneRouteTest --preview-whole-project-transitions
expect_failure 'a 2x PiP 1 s in shows source 2500 ms' LaneRouteTest --pip-at-1x
expect_failure 'a letter-animated title: export ordered' LaneRouteTest --refuse-letter-titles
expect_failure 'a PiP with a mask: export ordered' LaneRouteTest --refuse-masked-pips
expect_failure 'a picture with a mask: export ordered' LaneRouteTest --refuse-gl-pictures
expect_failure 'a preset sprite: export ordered' LaneRouteTest --refuse-preset-sprites
expect_failure 'a visualizer: export ordered' LaneRouteTest --refuse-waveforms
expect_failure 'loop mode 2: export ordered' LaneRouteTest --refuse-other-loops
java @"$RUNARGS" LanePlanTest || exit 1
java @"$RUNARGS" LaneRouteTest || exit 1

# Save/load pins (S3, S4) drive the REAL ProjectStorage, whose compile closure needs
# stubs-clipwarp (run-audioid.sh's set), so they compile into a second out dir.
STORE=tools/jvm-harness/out-lane-store
rm -rf "$STORE"; mkdir -p "$STORE"
SARGS=$(mktemp); SRUNARGS=$(mktemp)
trap 'rm -f "$ARGS" "$RUNARGS" "$SARGS" "$SRUNARGS"' EXIT
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $STORE";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$SARGS"
printf -- '-cp "%s;%s"\n' "$STORE" "$CP" > "$SRUNARGS"
javac @"$SARGS" tools/jvm-harness/lane/LaneRouteTest.java tools/jvm-harness/lane/LaneOrderPinsTest.java || exit 1
[ -f "$STORE/LaneOrderPinsTest.class" ] || { echo "no LaneOrderPinsTest class: the compile did not run"; exit 1; }
java @"$SRUNARGS" LaneOrderPinsTest || exit 1

# S4: what a RELEASE build decides, against a BuildConfig stub with DEBUG false.
REL=tools/jvm-harness/out-lane-release
rm -rf "$REL"; mkdir -p "$REL"
sed -e "s|-d $STORE|-d $REL|" -e 's|-sourcepath "|-sourcepath "tools/jvm-harness/lane/stubs-release;|' \
    "$SARGS" > "$REL/args"
printf -- '-cp "%s;%s"\n' "$REL" "$CP" > "$REL/runargs"
javac @"$REL/args" tools/jvm-harness/lane/LaneRouteTest.java tools/jvm-harness/lane/LaneShipTest.java || exit 1
[ -f "$REL/LaneShipTest.class" ] && [ -f "$REL/com/fadcam/BuildConfig.class" ] \
    || { echo "no LaneShipTest/BuildConfig class: the compile did not run"; exit 1; }
java @"$REL/runargs" LaneShipTest
