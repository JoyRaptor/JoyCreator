#!/usr/bin/env bash
# ExportTimeLeftTest: the export screen's "About 20 seconds left" is hidden until it is real and never says nothing is left.
#   bash tools/jvm-harness/run-exporttimeleft.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$ANDROID_JAR" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
OUT=tools/jvm-harness/out-exporttimeleft
rm -rf "$OUT"; mkdir -p "$OUT/r/com/fadcam"
cat > "$OUT/r/com/fadcam/R.java" <<'EOF'
package com.fadcam;
public final class R {
    public static final class string { public static final int export_left_few_seconds = 1, export_left_seconds = 2, export_left_hours_minutes = 3; }
    public static final class plurals { public static final int export_left_minutes = 1, export_left_hours = 2; }
}
EOF
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$ANDROID_JAR" "$OUT/r/com/fadcam/R.java" \
  app/src/main/java/com/fadcam/ui/faditor/export/ExportTimeLeft.java \
  tools/jvm-harness/ExportTimeLeftTest.java || exit 1
java -cp "$OUT$SEP$ANDROID_JAR" ExportTimeLeftTest
rc=$?; rm -rf "$OUT"; exit $rc
