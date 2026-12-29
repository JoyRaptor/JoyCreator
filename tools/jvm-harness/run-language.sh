#!/usr/bin/env bash
# P074, off device: JoybotLanguageTest (which language Joybot talks in, the line it adds to the AI's instructions) and
# JoybotWordsTest (his own tips and greetings in each language file). Pure Java; compiles in seconds, never Gradle.
#
# Usage:  bash tools/jvm-harness/run-language.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
OUT=tools/jvm-harness/out-language
rm -rf "$OUT"; mkdir -p "$OUT"

J=app/src/main/java/com/fadcam/ui/faditor/ai/joybot
S=tools/jvm-harness/stubs
javac -nowarn -encoding UTF-8 -Xprefer:source -d "$OUT" -sourcepath "tools/jvm-harness/joybot-bench/shim${SEP}$S${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  $S/androidx/annotation/NonNull.java $S/androidx/annotation/Nullable.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $J/JoybotLanguageWords.java $J/JoybotWords.java $J/TipBook.java $J/Greeting.java $J/LobbyGuide.java $J/Idea.java \
  tools/jvm-harness/JoybotLanguageTest.java tools/jvm-harness/JoybotWordsTest.java || exit 1
java -cp "$OUT" JoybotLanguageTest || exit 1
java -cp "$OUT" JoybotWordsTest
