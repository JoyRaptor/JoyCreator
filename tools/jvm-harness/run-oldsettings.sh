#!/usr/bin/env bash
# OldSettingsTest: an old settings file that names a dropped icon, used in the Play build (FR1-appicons). The app's own reader runs on a
# small stand-in for the phone (tools/jvm-harness/oldsettings). Needs the real org.json: the Gradle cache, or fetched once.
set -u
cd "$(dirname "$0")/../.." || exit 1
JSON=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2" -name 'json-20240303.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
JARS="${JC_HARNESS_JARS:-$HOME/.cache/jc-harness-jars}"
fetch() { mkdir -p "$JARS"; [ -s "$JARS/$2" ] || curl -fsSL --retry 6 --retry-delay 10 --retry-all-errors "$1/$2" -o "$JARS/$2" || { rm -f "$JARS/$2"; return 1; }; echo "$JARS/$2" | sed 's|^/c/|C:/|'; }
[ -n "$JSON" ] || JSON=$(fetch https://repo1.maven.org/maven2/org/json/json/20240303 json-20240303.jar)
[ -n "$JSON" ] || { echo "the org.json jar is not in the Gradle cache and could not be fetched"; exit 1; }
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
S=tools/jvm-harness OUT=tools/jvm-harness/out-oldsettings
rm -rf "$OUT"; mkdir -p "$OUT/src/com/fadcam"
# of the big settings class only the names the reader asks it for, as they stand there
{ echo "package com.fadcam; public class SharedPreferencesManager {"
  grep -E 'public static final String (PREF_STORAGE_MODE|PREF_CUSTOM_STORAGE_URI) *=' app/src/main/java/com/fadcam/SharedPreferencesManager.java
  echo "}"; } > "$OUT/src/com/fadcam/SharedPreferencesManager.java"
mkdir -p "$OUT/classes"
javac -nowarn -encoding UTF-8 -d "$OUT/classes" -cp "$JSON" $S/stubs/androidx/annotation/NonNull.java $S/stubs/androidx/annotation/Nullable.java \
  $(find $S/oldsettings -name '*.java') "$OUT/src/com/fadcam/SharedPreferencesManager.java" app/src/main/java/com/fadcam/{Constants,CameraType,VideoCodec}.java \
  app/src/main/java/cc/joycreator/settings/SettingsFile.java $S/OldSettingsTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT/classes$SEP$JSON" OldSettingsTest
