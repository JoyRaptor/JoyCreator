#!/usr/bin/env bash
# TalkTest: BOT-6's talk half (Joybot's chat -> the AI on the person's computer), off device.
# Pure Java plus the PC stand-in for org.json; compiles in seconds, never touches Gradle.
#
# Usage:  bash tools/jvm-harness/run-talk.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-talk
rm -rf "$OUT"; mkdir -p "$OUT"
B=app/src/main/java/com/fadcam/ui/faditor/ai/bridge

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $B/ComputerAi.java $B/TalkClient.java $B/TalkWords.java \
  tools/jvm-harness/TalkTest.java || exit 1
# jdk.net.unixdomain.tmpdir: on the owner's PC no AF_UNIX socket works under %LOCALAPPDATA% (the test's
# little HTTP server opens a selector).
mkdir -p C:/Temp 2>/dev/null
java -Djdk.net.unixdomain.tmpdir=C:/Temp -cp "$OUT" TalkTest
