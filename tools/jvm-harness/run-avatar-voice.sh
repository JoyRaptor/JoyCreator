#!/usr/bin/env bash
# TakeVoiceTest + VoiceCaptureTest: the voice kept with a take (stretch rule, 6 ms blend, WAV) and what a pass hears. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-voice.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-voice
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/avatar/perform/Wav.java \
  app/src/main/java/cc/joycreator/avatar/perform/TakeVoice.java \
  app/src/main/java/cc/joycreator/avatar/perform/VoiceCapture.java \
  app/src/main/java/cc/joycreator/avatar/perform/VoiceSync.java \
  tools/jvm-harness/TakeVoiceTest.java \
  tools/jvm-harness/VoiceCaptureTest.java || exit 1
java -cp "$OUT" TakeVoiceTest || exit 1
java -cp "$OUT" VoiceCaptureTest
[ $? = 0 ] || exit 1
# the room asks the clock to follow the sound BEFORE it asks the player: the other way round every stalled frame put the voice back (12-22)
R=app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java
f=$(grep -n "takeVoicePlayer.follow(\|VoiceSync.follow(" $R | head -1 | cut -d: -f1); p=$(grep -n "takeVoicePlayer.frame(" $R | head -1 | cut -d: -f1)
[ -n "$f" ] && [ -n "$p" ] && [ "$f" -lt "$p" ] && echo "ok   the clock follows the voice before the voice is put on the clock" || { echo "FAIL the room puts the voice on the late clock before the clock follows it"; exit 1; }
