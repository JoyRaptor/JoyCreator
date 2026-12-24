#!/usr/bin/env bash
# LiveLanesTest - AUD-live: the preview's sound lanes, mixed into one sound, stay with the film on a made-up phone.
# SourceRunTest - pieces cut from one running reader are what the export reads for each, to the sample.
cd "$(dirname "$0")/../.." || exit 1
rm -rf tools/jvm-harness/out-livelanes; mkdir -p tools/jvm-harness/out-livelanes
L=app/src/main/java/com/fadcam/ui/faditor/audio/live
javac -encoding UTF-8 -d tools/jvm-harness/out-livelanes $L/LanePiece.java $L/PieceSound.java $L/LaneMixer.java $L/FilmClock.java $L/LaneFollower.java $L/LaneWay.java $L/OpeningTime.java $L/SourceRun.java app/src/main/java/com/fadcam/ui/faditor/sound/JoinRamp.java tools/jvm-harness/LiveLanesTest.java tools/jvm-harness/SourceRunTest.java || exit 1
java -cp tools/jvm-harness/out-livelanes com.fadcam.ui.faditor.audio.live.LiveLanesTest || exit 1
java -cp tools/jvm-harness/out-livelanes com.fadcam.ui.faditor.audio.live.SourceRunTest || exit 1
