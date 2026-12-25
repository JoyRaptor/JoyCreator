#!/usr/bin/env bash
# WebPageTest: a saved web page (cc.joycreator.webpage): words, file, marker, and what may be brought. Nothing goes online.
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$ANDROID_JAR" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
MODS="$HOME/.gradle/caches/modules-2/files-2.1"
OUT=tools/jvm-harness/out-webpage
rm -rf "$OUT"; mkdir -p "$OUT/aar" "$OUT/classes"
OKHTTP=$(grep '^okhttp = "' gradle/libs.versions.toml | cut -d'"' -f2)
AAR=$(find -L "$MODS/com.squareup.okhttp3/okhttp-android/$OKHTTP" -name '*.aar' 2>/dev/null | head -1)
[ -n "$AAR" ] || { echo "okhttp $OKHTTP is not in the Gradle cache"; exit 1; }
cp "$AAR" "$OUT/aar/okhttp.zip"
if [ -n "${JAVA_HOME:-}" ]; then JB="$(cd "$JAVA_HOME" && pwd)/bin/"; else JB=""; fi
( cd "$OUT/aar" && "${JB}jar" xf okhttp.zip classes.jar ) || exit 1
newest() { find -L "$MODS/$1" -name "$2" ! -name '*sources*' 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|'; }
SEP=':'; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
CP="$OUT/aar/classes.jar$SEP$(newest com.squareup.okio/okio-jvm 'okio-jvm-*.jar')$SEP$(newest org.jetbrains.kotlin/kotlin-stdlib 'kotlin-stdlib-*.jar')$SEP$(newest com.google.code.gson/gson 'gson-2*.jar')$SEP$ANDROID_JAR"
javac -nowarn -encoding UTF-8 -d "$OUT/classes" -cp "$CP" tools/jvm-harness/stubs/android/os/Build.java tools/jvm-harness/stubs-safefetch/android/util/Log.java \
  app/src/main/java/cc/joycreator/web/{HomeNet,SafeFetch}.java "${PAGE_SRC:-app/src/main/java/cc/joycreator/webpage}"/WebPage{Text,File,Mark,Gate,Clean}.java \
  tools/jvm-harness/webpage/*.java tools/jvm-harness/WebPageTest.java || exit 1
java -cp "$OUT/classes$SEP$CP" cc.joycreator.webpage.WebPageTest
