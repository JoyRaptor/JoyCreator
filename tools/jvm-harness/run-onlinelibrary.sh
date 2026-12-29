#!/usr/bin/env bash
# "My online library" (P121), off device: OnlineLibraryTest, from the address to the card, and OnlineLibraryWebTest, what
# it really asks of a website, through the app's own fetcher (jars found as run-safefetch.sh finds them).
set -u
cd "$(dirname "$0")/../.." || exit 1
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$ANDROID_JAR" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
MODS="$HOME/.gradle/caches/modules-2/files-2.1"
OUT=tools/jvm-harness/out-onlinelibrary
rm -rf "$OUT"; mkdir -p "$OUT/aar" "$OUT/classes"
OKHTTP=$(grep '^okhttp = "' gradle/libs.versions.toml | cut -d'"' -f2)
AAR=$(find -L "$MODS/com.squareup.okhttp3/okhttp-android/$OKHTTP" -name '*.aar' 2>/dev/null | head -1)
[ -n "$AAR" ] || { echo "okhttp $OKHTTP is not in the Gradle cache"; exit 1; }
cp "$AAR" "$OUT/aar/okhttp.zip"
if [ -n "${JAVA_HOME:-}" ]; then JB="$(cd "$JAVA_HOME" && pwd)/bin/"; else JB=""; fi
( cd "$OUT/aar" && "${JB}jar" xf okhttp.zip classes.jar ) || exit 1
newest() { find -L "$MODS/$1" -name "$2" ! -name '*sources*' 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|'; }
SEP=':'; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
CP="$OUT/aar/classes.jar$SEP$(newest com.squareup.okio/okio-jvm 'okio-jvm-*.jar')$SEP$(newest org.jetbrains.kotlin/kotlin-stdlib 'kotlin-stdlib-*.jar')$SEP$ANDROID_JAR"
LIB=app/src/main/java/cc/joycreator/library
SLIDES=app/src/main/java/com/fadcam/ui/faditor/slides
"${JB}javac" -nowarn -encoding UTF-8 -d "$OUT/classes" -cp "$CP" \
  tools/jvm-harness/stubs/androidx/annotation/{NonNull,Nullable}.java \
  tools/jvm-harness/stubs/android/os/Build.java tools/jvm-harness/stubs-safefetch/android/util/Log.java \
  $LIB/{CardParts,LibraryAddress,LibraryCheck,LibraryCopy,LibraryFetch,LibraryItem,LibraryList,LibraryTrouble,LibraryWeb,OnlineLibrary,StyleCleaner,WayInRule}.java \
  $SLIDES/{SlideOffline,SlideContract,SlideDesigns}.java app/src/main/java/cc/joycreator/web/{HomeNet,SafeFetch}.java \
  tools/jvm-harness/OnlineLibraryTest.java tools/jvm-harness/OnlineLibraryWebTest.java || exit 1
"${JB}java" -cp "$OUT/classes$SEP$CP" OnlineLibraryTest || exit 1
"${JB}java" -cp "$OUT/classes$SEP$CP" cc.joycreator.web.OnlineLibraryWebTest
