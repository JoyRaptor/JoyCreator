#!/usr/bin/env bash
# A phone test that Android ends leaves an emulator's screen small or turned; the next class puts it back as it starts. On a
# real phone it must never write anything: ScreenSize.atStart decides, and is asked here with every mix of what it can find.
# The REAL ScreenSize; plain javac. android.jar is only compiled against, JUnit is a stand-in.
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
AJ=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$AJ" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
OUT=tools/jvm-harness/out-screenback.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -proc:none -d "$OUT" -cp "$AJ" app/src/androidTest/java/cc/joycreator/ScreenSize.java \
  tools/jvm-harness/screenback/org/junit/AssumptionViolatedException.java \
  tools/jvm-harness/screenback/cc/joycreator/ScreenBackCheck.java || exit 1
java -cp "$OUT" cc.joycreator.ScreenBackCheck || exit 1
# and it is really asked: the listener stands in the tests' manifest
grep -q 'cc.joycreator.ScreenBack[,"]' app/src/androidTest/AndroidManifest.xml || { echo "FAIL the tests' manifest does not name cc.joycreator.ScreenBack"; exit 1; }
