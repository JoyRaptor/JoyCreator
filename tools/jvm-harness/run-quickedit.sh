#!/usr/bin/env bash
# PTK-1 (owner 12-17): the player toolkit's pure half (names, recipes, crops, shrink, cuts, the cleanup offer).
# With "ffmpeg" as the first argument it also runs every recipe through the PC's FFmpeg and measures the copies.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-quickedit.$$
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 --release 11 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/com/fadcam/ui/player/edit/EditStack.java \
  app/src/main/java/com/fadcam/ui/player/edit/LiveLook.java \
  app/src/main/java/com/fadcam/ui/player/edit/AutoFix.java \
  app/src/main/java/com/fadcam/ui/player/edit/CaptionCues.java \
  app/src/main/java/com/fadcam/ui/player/edit/FaceBlur.java \
  app/src/main/java/com/fadcam/ui/player/edit/MusicBed.java \
  app/src/main/java/com/fadcam/ui/player/edit/Steer.java \
  app/src/main/java/com/fadcam/ui/player/edit/LookOver.java \
  app/src/main/java/com/fadcam/ui/player/edit/TitleCard.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEdit.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEdits.java \
  app/src/main/java/com/fadcam/ui/player/edit/MediaFacts.java \
  app/src/main/java/com/fadcam/ui/player/edit/FrameMath.java \
  app/src/main/java/com/fadcam/ui/player/edit/LookFilters.java \
  app/src/main/java/com/fadcam/ui/player/edit/KeepCut.java \
  app/src/main/java/com/fadcam/ui/player/edit/EditRecipe.java \
  app/src/main/java/com/fadcam/ui/player/edit/CopyNames.java \
  app/src/main/java/com/fadcam/ui/player/edit/EditTrail.java \
  app/src/main/java/com/fadcam/ui/player/edit/QuickEditWords.java \
  app/src/main/java/com/fadcam/ui/player/edit/ShakeTracker.java \
  app/src/main/java/com/fadcam/ui/player/edit/SteadyPath.java \
  app/src/main/java/com/fadcam/ui/player/edit/FacePath.java \
  tools/jvm-harness/QuickEditTest.java tools/jvm-harness/QuickEditFfmpegTest.java || exit 1
java -cp "$OUT" QuickEditTest || exit 1
if [ "${1:-}" = "ffmpeg" ]; then java -cp "$OUT" QuickEditFfmpegTest || exit 1; fi
