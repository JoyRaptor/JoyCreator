#!/usr/bin/env bash
# VoiceTakeTest: a voice take on its way into a project (the file's head, the note beside it, its place on the timeline).
#   bash tools/jvm-harness/run-voicetake.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-voicetake
mkdir -p "$OUT/src/androidx/annotation"
for n in NonNull Nullable; do echo "package androidx.annotation; public @interface $n {}" > "$OUT/src/androidx/annotation/$n.java"; done
A=app/src/main/java/com/fadcam/ui/faditor/audio
javac -nowarn -encoding UTF-8 -d "$OUT" "$OUT"/src/androidx/annotation/*.java \
  $A/VoiceWav.java $A/TakeNote.java $A/TakeClock.java tools/jvm-harness/VoiceTakeTest.java || exit 1
java -cp "$OUT" VoiceTakeTest
