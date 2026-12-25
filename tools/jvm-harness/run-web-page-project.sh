#!/usr/bin/env bash
# WebPageProjectTest: a saved web page (P120) in a project, through the REAL ProjectStorage, off device: the version stamp,
# save and reopen, the last page deleted. Then "today's app": the same folder opened by the code of WEB_OLD (a joy-creator
# commit from before web pages), compiled from that commit itself. Classpath and stubs are run-docobject.sh's.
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

OUT=tools/jvm-harness/out-web-page-project
OLD="${WEB_OLD:-a98682c1da1b2a3d169bae2bc24fa1f3f45c3beb}"
rm -rf "$OUT"; mkdir -p "$OUT/new" "$OUT/old" "$OUT/old-src" "$OUT/old-test" "$OUT/root"
git cat-file -e "$OLD^{commit}" 2>/dev/null || git fetch -q --depth 1 origin "$OLD"   # a shallow checkout
git archive "$OLD" app/src/main/java studiokit/src/main/java | tar -x -C "$OUT/old-src" || exit 1
[ -d "$OUT/old-src/app" ] || { echo "no old app: is $OLD fetched?"; exit 1; }

build() {   # where, the app's sources, the test
  { echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT/$1"
    printf -- '-cp "%s"\n' "$CP"
    printf -- '-sourcepath "tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;%s"\n' "$2"; } > "$OUT/$1.args"
  javac @"$OUT/$1.args" tools/jvm-harness/WorkLossStorageTest.java "${@:3}" || exit 1
  [ -f "$OUT/$1/WebPageProjectTest.class" ] || { echo "the compile did not run"; exit 1; }
  rm -f "$OUT/$1"/android/os/Build.class "$OUT/$1"/android/os/Build\$*.class
  printf -- '-cp "%s;%s"\n' "$OUT/$1" "$CP" > "$OUT/$1.run"
}

build new "app/src/main/java;studiokit/src/main/java" tools/jvm-harness/WebPageProjectTest.java tools/jvm-harness/webpage/WebPageMade.java
# The old app has no web page to name, so it gets the test without this tree's half
sed '/static void fresh() throws/,$d' tools/jvm-harness/WebPageProjectTest.java > "$OUT/old-test/WebPageProjectTest.java"
printf '    static void fresh() { }\n}\n' >> "$OUT/old-test/WebPageProjectTest.java"
build old "$OUT/old-src/app/src/main/java;$OUT/old-src/studiokit/src/main/java" "$OUT/old-test/WebPageProjectTest.java"

java @"$OUT/new.run" WebPageProjectTest new "$OUT/root"; A=$?
java @"$OUT/old.run" WebPageProjectTest old "$OUT/root"; B=$?
[ $A -eq 0 ] && [ $B -eq 0 ]
