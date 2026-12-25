#!/usr/bin/env bash
# P073 (2026-12-10): voiceover from text. The REAL SpeechChunks (pieces the speech engine takes) and WavJoin
# (joining the pieces, exact length at any sample rate). Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-voiceover.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-voiceover.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
A=app/src/main/java/com/fadcam/ui/faditor/audio
javac -nowarn -encoding UTF-8 -d "$OUT" $A/SpeechChunks.java $A/WavJoin.java $A/SpeechTimes.java $A/SpokenNote.java $A/VoiceNames.java tools/jvm-harness/voiceover/VoiceoverTest.java || exit 1
java -cp "$OUT" VoiceoverTest
