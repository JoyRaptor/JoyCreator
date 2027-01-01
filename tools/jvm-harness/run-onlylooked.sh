#!/usr/bin/env bash
# OnlyLookedTest (STU-opensaves): a save that says nothing new leaves project.json and its time alone, so a project that was only
# looked at does not pass for changed beside another phone's copy. Real ProjectStorage and SharedCopy; classpath as run-angles.sh.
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

OUT=tools/jvm-harness/out-onlylooked.$$
trap 'rm -rf "tools/jvm-harness/out-onlylooked.$$"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT/c"
# jar comes with javac; unzip is not on every machine
(cd "$OUT" && jar xf ../../../app/libs/ffmpeg-kit-full-6.0-2.LTS.aar classes.jar && mv classes.jar ffmpeg.jar) || { echo "no classes.jar out of the ffmpeg library"; exit 1; }
CP="$CP;$OUT/ffmpeg.jar"
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
{ echo "-nowarn"; echo "-encoding UTF-8"; printf -- '-cp "%s"\n' "$CP"; printf -- '-sourcepath "%s"\n' "$SRC"; } > "$OUT/args"
printf -- '-cp "%s/c;%s"\n' "$OUT" "$CP" > "$OUT/run"
javac @"$OUT/args" -d "$OUT/c" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/OnlyLookedTest.java || exit 1
[ -f "$OUT/c/OnlyLookedTest.class" ] || { echo "no OnlyLookedTest class: the compile did not run"; exit 1; }
rm -f "$OUT"/c/android/os/Build.class "$OUT"/c/android/os/Build\$*.class
java @"$OUT/run" OnlyLookedTest
