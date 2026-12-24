#!/usr/bin/env bash
# OldTakeTimesTest - AUD-old: screen recordings made before 2026-12-24 are told by their numbers and put right.
# The films are written by the film writer as it was then (media3's own history), and by today's, whose films must never be
# taken for old ones. MEDIA3_PATCHED as in run-fragmenttimes.sh.
#
# Usage:  bash tools/jvm-harness/run-oldtaketimes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

# R.jar on the classpath. The FX processors themselves need nothing from resources, but the
# compile CLOSURE reaches them: wiring FxChain into MasterPlaybackEngine (the C1.E preview/export
# parity work) pulls in UI classes that reference R, and without it this harness died with 22
# "package R does not exist" errors while the app itself compiled fine. A harness that breaks
# when the feature it guards gets wired up is a harness that stops guarding exactly when it
# matters. Same path typecheck.sh uses.
RJAR="app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/defaultDebug/processDefaultDebugResources/R.jar"
[ -f "$RJAR" ] || echo "WARNING: no R.jar — run a real build once if R.* references fail"
# our library's own classes stand before any other media3 a cache holds
CP="$ANDROID_JAR;$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')$RJAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"

OUT=tools/jvm-harness/out-oldtaketimes
rm -rf "$OUT"; mkdir -p "$OUT/old" "$OUT/new" "$OUT/src"

PART=libraries/muxer/src/main/java/androidx/media3/muxer/FragmentedMp4Writer.java
git -C "$M3" show "HEAD:$PART" > "$OUT/src/FragmentedMp4Writer.java" 2>/dev/null
grep -q getTrackDuration "$OUT/src/FragmentedMp4Writer.java" || { echo "the writer as it was is not in $M3"; exit 1; }
bad=0
one() {  # <old|new> <the writer> [argument]
  local ARGS RUNARGS; ARGS=$(mktemp); RUNARGS=$(mktemp)
  { echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT/$1"; printf -- '-cp "%s"\n' "$CP"; echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
  printf -- '-cp "%s;%s"\n' "$OUT/$1" "$CP" > "$RUNARGS"
  javac @"$ARGS" tools/jvm-harness/stubs-soundcuts/android/text/TextUtils.java "$2" app/src/main/java/com/fadcam/media/OldTakeTimes.java \
    tools/jvm-harness/FragmentTimesTest.java tools/jvm-harness/OldTakeTimesTest.java && java @"$RUNARGS" androidx.media3.muxer.OldTakeTimesTest ${3:-} || bad=1
}
one old "$OUT/src/FragmentedMp4Writer.java"
one new "${MEDIA3_PATCHED:-$M3}/$PART" today
exit $bad
