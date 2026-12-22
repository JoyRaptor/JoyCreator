#!/usr/bin/env bash
# HelpPickTest + HelpQuestionsTest + HelpActionsTest (BOT2-b): Joybot's instructions carry only the help that fits the question,
# and help_topic reads any other topic. Pure Java, no Gradle: javac finds what the tests need on the sourcepath.
#
# Usage:  bash tools/jvm-harness/run-helppick.sh            # the checks
#         bash tools/jvm-harness/run-helppick.sh --old      # positive control: the old whole-book prompt must FAIL
set -u
cd "$(dirname "$0")/../.." || exit 1

SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
SRC="tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java"

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"   # P107: the Context stub names ContentResolver, a real Android class
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
OUT=tools/jvm-harness/out-helppick
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -Xprefer:source -cp "$ANDROID_JAR" -d "$OUT" -sourcepath "$SRC" \
  tools/jvm-harness/HelpPickTest.java tools/jvm-harness/HelpActionsTest.java tools/jvm-harness/HelpQuestionsTest.java || exit 1

if [ "${1:-}" = "--old" ]; then
  java -Dhelp.old=true -cp "$OUT" HelpPickTest
  exit $?
fi
java -cp "$OUT" HelpPickTest || exit 1
echo
java -cp "$OUT" HelpQuestionsTest || exit 1
echo
java -cp "$OUT" com.fadcam.ui.faditor.ai.actions.HelpActionsTest
