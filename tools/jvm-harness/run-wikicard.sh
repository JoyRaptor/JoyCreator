#!/usr/bin/env bash
# WikiCardTest: P122, off device: a card from a Wikipedia article. Recorded answers (fixtures/wiki, see its README) through the
# real reader, points, layout and credit, and the saved record through the REAL ProjectStorage. Never touches the network.
# Classpath and stubs are run-docobject.sh's.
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

# The recorded answers of the emulator walk are in debug builds only: main never names their folder, and the release's own
# WikiStandIn is empty.
if grep -rn 'wiki_recorded' app/src --include='*' | grep -v '^app/src/debug/'; then echo 'FAIL recorded answers outside the debug build'; exit 1; fi
grep -q 'static WikiNet net(Context c) { return null; }' app/src/release/java/cc/joycreator/wiki/WikiStandIn.java \
  || { echo 'FAIL the release WikiStandIn answers something'; exit 1; }

OUT=tools/jvm-harness/out-wikicard
rm -rf "$OUT"; mkdir -p "$OUT"
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  printf -- '-sourcepath "%s"\n' "$SRC"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/WikiCardTest.java tools/jvm-harness/WikiEdgeTest.java || exit 1
[ -f "$OUT/WikiCardTest.class" ] || { echo "no WikiCardTest class: the compile did not run"; exit 1; }
rm -f "$OUT"/android/os/Build.class "$OUT"/android/os/Build\$*.class
rm -rf "$OUT/older"; mkdir -p "$OUT/older"
java @"$RUNARGS" WikiCardTest "$OUT/older"; CARD=$?
# The card at its edges: odd answers, odd pictures, every shape of film, two cards.
java @"$RUNARGS" WikiEdgeTest || CARD=1

# The app from before the card, as it really was: its model and storage from the last commit without P122.
BEFORE=cf31cc38a83195a20ff57f5ba669bd3e52af8745
# GitHub's clone holds the newest commit only: that one old commit is fetched, and without it this fails. It used to be
# skipped with the card's own result, so GitHub never ran this half and nobody saw it had stopped compiling.
if ! git cat-file -e "$BEFORE^{commit}" 2>/dev/null; then
  git fetch --quiet --depth 1 origin "$BEFORE" 2>/dev/null || true
fi
if ! git cat-file -e "$BEFORE^{commit}" 2>/dev/null; then
  echo "FAIL the older app's test did not run: commit $BEFORE is not in this clone and could not be fetched from origin"
  echo "WikiOlderAppTest: 0 passed, 1 failed"
  exit 1
fi
OLD=tools/jvm-harness/out-wikicard-older
rm -rf "$OLD"; mkdir -p "$OLD"
# FragmentedMp4Remuxer: that storage calls it, and the app has replaced it since.
for f in ui/faditor/model/TextOverlayItem.java ui/faditor/model/FaditorProject.java ui/faditor/project/ProjectStorage.java \
    playback/FragmentedMp4Remuxer.java; do
  mkdir -p "$OLD/src/com/fadcam/$(dirname "$f")"
  git show "$BEFORE:app/src/main/java/com/fadcam/$f" > "$OLD/src/com/fadcam/$f" || exit 1
done
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OLD";
  printf -- '-cp "%s"\n' "$CP";
  printf -- '-sourcepath "%s"\n' "$OLD/src;$SRC"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OLD" "$CP" > "$RUNARGS"
# The storage helper of that day too: today's asks the storage for things it could not do yet.
git show "$BEFORE:tools/jvm-harness/WorkLossStorageTest.java" > "$OLD/src/WorkLossStorageTest.java" || exit 1
javac @"$ARGS" "$OLD/src/WorkLossStorageTest.java" tools/jvm-harness/WikiOlderAppTest.java || exit 1
rm -f "$OLD"/android/os/Build.class "$OLD"/android/os/Build\$*.class
java @"$RUNARGS" WikiOlderAppTest "$OUT/older" "$(cat "$OUT/older/id")"
[ $? -eq 0 ] && [ "$CARD" -eq 0 ]
