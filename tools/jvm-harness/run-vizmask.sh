#!/usr/bin/env bash
# VisualizerMaskTest: STU-maskwhere, a visualizer's mask through the REAL ProjectStorage, and the app from before it, which must open
# such a project read-only. Classpath and stubs are run-wikicard.sh's.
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

OUT=tools/jvm-harness/out-vizmask
rm -rf "$OUT"; mkdir -p "$OUT/older"
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
ARGS=$(mktemp); RUNARGS=$(mktemp)
args() { # where to, which sources
  { echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $1"; printf -- '-cp "%s"\n' "$CP"; printf -- '-sourcepath "%s"\n' "$2"; } > "$ARGS"
  printf -- '-cp "%s;%s"\n' "$1" "$CP" > "$RUNARGS"
}
args "$OUT" "$SRC"
javac @"$ARGS" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/VisualizerMaskTest.java || exit 1
rm -f "$OUT"/android/os/Build.class "$OUT"/android/os/Build\$*.class
java @"$RUNARGS" VisualizerMaskTest "$OUT/older"; NEW=$?

# The last commit without the mask. GitHub's clone holds the newest commit only, so it is fetched.
BEFORE=0a4b8980cafb5b15abb716bba8bdf8308e19dca2
git cat-file -e "$BEFORE^{commit}" 2>/dev/null || git fetch --quiet --depth 1 origin "$BEFORE" 2>/dev/null || true
if ! git cat-file -e "$BEFORE^{commit}" 2>/dev/null; then
  echo "FAIL the older app's test did not run: commit $BEFORE is not in this clone and could not be fetched from origin"
  echo "VisualizerMaskOlderAppTest: 0 passed, 1 failed"
  exit 1
fi
OLD=tools/jvm-harness/out-vizmask-older
rm -rf "$OLD"; mkdir -p "$OLD/src/com/fadcam/ui/faditor/model" "$OLD/src/com/fadcam/ui/faditor/project"
for f in model/WaveformOverlayInstance.java model/FaditorProject.java project/ProjectStorage.java; do
  git show "$BEFORE:app/src/main/java/com/fadcam/ui/faditor/$f" > "$OLD/src/com/fadcam/ui/faditor/$f" || exit 1
done
git show "$BEFORE:tools/jvm-harness/WorkLossStorageTest.java" > "$OLD/src/WorkLossStorageTest.java" || exit 1
args "$OLD" "$OLD/src;$SRC"
javac @"$ARGS" "$OLD/src/WorkLossStorageTest.java" tools/jvm-harness/VisualizerMaskOlderAppTest.java || exit 1
rm -f "$OLD"/android/os/Build.class "$OLD"/android/os/Build\$*.class
java @"$RUNARGS" VisualizerMaskOlderAppTest "$OUT/older" "$(cat "$OUT/older/id")"
[ $? -eq 0 ] && [ "$NEW" -eq 0 ]
