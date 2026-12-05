#!/usr/bin/env bash
# MotionLayerTest -- STU-7 plan step 3: an effect layer's Motion Blur card, lent to every moving
# thing beneath it (MotionLayers), through the REAL model, ProjectStorage, FootageSpans and the
# picture-at-rest rule.
# Usage: bash tools/jvm-harness/run-motionlayer.sh
# Negative controls: each fault below is planted into a copy of the source and must FAIL the test.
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

APP=app/src/main/java/com/fadcam/ui/faditor
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'

# run_one <out dir> [fault]: compile and run the test; with a fault, against a copy of the source with it planted.
run_one() {
  local out=$1 fault=${2:-} src=$SRC planted=
  rm -rf "$out"; mkdir -p "$out"
  if [ -n "$fault" ]; then
    local f pat
    case "$fault" in
      noresolve) f=motion/MotionLayers.java;      pat='s/if (overlaps(start, end, from, to)) item.setMotionBorrow/if (false) item.setMotionBorrow/' ;;
      owncard)   f=motion/MotionBlurItem.java;    pat='s/return hasMotionBlurCard() ? null : getMotionBorrow();/return getMotionBorrow();/' ;;
      nowindow)  f=motion/MotionLayers.java;      pat='s/keys.windowed(from, to, shutter)/keys/' ;;
      ownonly)   f=model/FootageSpans.java;       pat='s/!clip.blurOn()/!clip.isRigidMotionBlurEnabled()/' ;;
      noload)    f=project/ProjectStorage.java;   pat='/com.fadcam.ui.faditor.motion.MotionLayers.resolve(project.getTimeline());/d' ;;
      above)     f=motion/MotionLayers.java;      pat='s/for (int j = 0; j < i; j++) {/for (int j = 0; j < entries.size(); j++) {/' ;;
      onecap)    f=model/FootageSpans.java;       pat='s/return keys.everBlurs(shutter);/return keys.everBlurs(shutter) \&\& keys.maxAngle(shutter) <= 360;/' ;;
      cadence)   f=export/GlImageOverlayEffect.java; pat='s/TextOverlayItem::blurOn/TextOverlayItem::isRigidMotionBlurEnabled/' ;;
      *) echo "unknown fault $fault"; return 2 ;;
    esac
    local base="$out/fault-src"
    mkdir -p "$base/com/fadcam/ui/faditor/$(dirname "$f")"
    sed "$pat" "$APP/$f" > "$base/com/fadcam/ui/faditor/$f"
    if cmp -s "$APP/$f" "$base/com/fadcam/ui/faditor/$f"; then echo "fault $fault planted nothing"; return 2; fi
    src="$base;$src"
    planted="-Dmotionlayer.faultsrc=$base"
  fi
  local args runargs
  args=$(mktemp); runargs=$(mktemp)
  { echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $out";
    printf -- '-cp "%s"\n' "$CP";
    printf -- '-sourcepath "%s"\n' "$src"; } > "$args"
  printf -- '-cp "%s;%s"\n' "$out" "$CP" > "$runargs"
  javac @"$args" tools/jvm-harness/MotionLayerTest.java || { rm -f "$args" "$runargs"; return 3; }
  [ -f "$out/MotionLayerTest.class" ] || { echo "no MotionLayerTest class -- the compile did not run"; rm -f "$args" "$runargs"; return 3; }
  java @"$runargs" $planted MotionLayerTest
  local rc=$?
  rm -f "$args" "$runargs"
  return $rc
}

OUT=tools/jvm-harness/out-motionlayer
bad=0
for fault in noresolve owncard nowindow ownonly noload above onecap cadence; do
  if run_one "$OUT-fault" "$fault" > "$OUT-fault.log" 2>&1; then
    echo "Negative control passed unexpectedly: $fault"; cat "$OUT-fault.log"; bad=1
  elif [ $? -ne 1 ]; then
    echo "Negative control failed to build or plant: $fault"; cat "$OUT-fault.log"; bad=1
  else
    echo "Negative control rejected: $fault ($(grep -m1 '^FAIL' "$OUT-fault.log"))"
  fi
done
rm -rf "$OUT-fault" "$OUT-fault.log"
run_one "$OUT" || exit 1
exit $bad
