#!/usr/bin/env bash
# Edge-case hunt on the recordings move (FR2-d) and on saving into Downloads: cases the suites beside them do not have.
# Some parts FAIL on purpose: they are faults written up for the session that owns that code. That is why this is a
# script of its own and not part of tools/joyfolder-tests/run.sh or run-saverun.sh.
# Usage: bash tools/jvm-harness/run-move-hunt.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-move-hunt
rm -rf tools/jvm-harness/out-move-hunt; mkdir -p "$OUT/move" "$OUT/save"
GSON=$(ls "${GRADLE_USER_HOME:-$HOME/.gradle}"/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | tail -1)
if [ -z "$GSON" ]; then echo "no gson jar in the Gradle cache"; exit 1; fi
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
bad=0
javac -nowarn -encoding UTF-8 --release 11 -cp "$GSON" -d "$OUT/move" studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/joyfolder-tests/RecordingsMoveTests.java tools/joyfolder-tests/RecordingsMoveHuntTests.java || exit 1
java -Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT/move$SEP$GSON" RecordingsMoveHuntTests || bad=1
javac -nowarn -encoding UTF-8 -d "$OUT/save" app/src/main/java/cc/joycreator/files/SaveRun.java tools/jvm-harness/SaveRunHuntTest.java || exit 1
java -cp "$OUT/save" cc.joycreator.files.SaveRunHuntTest || bad=1
exit $bad
