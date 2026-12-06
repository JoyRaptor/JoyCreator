#!/usr/bin/env bash
# JoybotTipsTest: the room's Joybot button opens his sheet of tips, as the pilot's (checklist 7). Pure Java plus source checks; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-joytips.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-joytips
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/JoybotTipList.java tools/jvm-harness/JoybotTipsTest.java || exit 1
java -cp "$OUT" JoybotTipsTest
