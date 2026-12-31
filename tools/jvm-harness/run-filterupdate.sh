#!/usr/bin/env bash
# FilterUpdateTest: a clip with a look and sliders, saved and never reopened, gives the film it gave before STU-filterreopen.
# Through the real ProjectStorage, as the export reads it. Classpath and stubs are run-clippan.sh's.
# FILTERUPDATE_BASE=<git rev> compiles ProjectStorage, FxGradeMigration and EffectStack from that revision: f180928509 (before the
# row) must pass, 30facc72f0 (the row's first try, which left such a clip alone) must FAIL.
#
# Usage:  bash tools/jvm-harness/run-filterupdate.sh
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

OUT=tools/jvm-harness/out-filterupdate
rm -rf "$OUT"; mkdir -p "$OUT"

SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
if [ -n "${FILTERUPDATE_BASE:-}" ]; then
  BASE="$OUT/base-src"
  for f in project/ProjectStorage.java fx/FxGradeMigration.java effects/EffectStack.java; do
    mkdir -p "$BASE/com/fadcam/ui/faditor/$(dirname "$f")"
    git show "$FILTERUPDATE_BASE:app/src/main/java/com/fadcam/ui/faditor/$f" \
      > "$BASE/com/fadcam/ui/faditor/$f" || exit 1
  done
  SRC="$BASE;$SRC"
  echo "(positive control: ProjectStorage, FxGradeMigration, EffectStack from $FILTERUPDATE_BASE)"
fi

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  printf -- '-sourcepath "%s"\n' "$SRC"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/FilterUpdateTest.java || exit 1
# Positive control on the COMPILE itself — the run-matte lesson.
[ -f "$OUT/FilterUpdateTest.class" ] || { echo "no FilterUpdateTest class — the compile did not run"; exit 1; }

# The ProjectStorage closure compiles stubs-clipwarp's Build (no DEVICE); at run time media3's Util
# needs the real field, so android.jar's Build must answer (run-audiobuses.sh's fix).
rm -f "$OUT"/android/os/Build.class "$OUT"/android/os/Build\$*.class
java @"$RUNARGS" FilterUpdateTest
