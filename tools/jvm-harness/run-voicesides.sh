#!/usr/bin/env bash
# VoiceSidesTest - the two sides of a recording as one voice for the clean-ups, and the guard before the de-esser. Pure Java.
# The whole clean-up on such sound, with the real networks: SPEECH=<file> python tools/jvm-harness/run-voicepreview.py VoiceAwkwardTest
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-voicesides
rm -rf "$OUT"; mkdir -p "$OUT"
A=app/src/main/java/com/fadcam/ui/faditor/audio
javac -nowarn -encoding UTF-8 -d "$OUT" $A/VoiceSides.java $A/VoiceCleanChains.java app/src/main/java/com/fadcam/ui/faditor/transcript/LostVoice.java tools/jvm-harness/VoiceSidesTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.audio.VoiceSidesTest || exit 1
