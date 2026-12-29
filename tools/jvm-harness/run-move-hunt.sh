#!/usr/bin/env bash
# Edge-case hunt on the recordings move (FR2-d) and on saving into Downloads: cases the suites beside them do not have.
# Green while the faults it found are there: each prints "KNOWN FAULT, still there: ..." and passes. The day one is mended
# its check fails with "mended: turn this check round", so whoever mends it turns the check from known() back to is().
# Usage: bash tools/jvm-harness/run-move-hunt.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-move-hunt
rm -rf tools/jvm-harness/out-move-hunt; mkdir -p "$OUT/move" "$OUT/save"
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
if [ -z "$GSON" ]; then echo "no gson jar in the Gradle cache"; exit 1; fi
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; GSON=$(cygpath -w "$GSON");; esac
bad=0
javac -nowarn -encoding UTF-8 --release 11 -cp "$GSON" -d "$OUT/move" studiokit/src/main/java/com/fadcam/joyfolder/*.java \
  tools/joyfolder-tests/RecordingsMoveTests.java tools/joyfolder-tests/RecordingsMoveHuntTests.java || exit 1
java -Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT/move$SEP$GSON" RecordingsMoveHuntTests || bad=1
javac -nowarn -encoding UTF-8 -d "$OUT/save" app/src/main/java/cc/joycreator/files/SaveRun.java tools/jvm-harness/SaveRunHuntTest.java || exit 1
java -cp "$OUT/save" cc.joycreator.files.SaveRunHuntTest || bad=1
exit $bad
