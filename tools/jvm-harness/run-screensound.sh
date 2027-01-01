#!/usr/bin/env bash
# ScreenSoundTest - CAP-screensound: 54 minutes of a screen recording's sound on a made clock, a click each second.
# The app's own HeardClock, TakeClock and SoundFeed; the microphone, the encoders and the busy phone are made.
# Usage:  bash tools/jvm-harness/run-screensound.sh [minutes]      TRACE=true names every click out of its place
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-screensound
trap 'case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; esac' EXIT
case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; *) exit 1;; esac
mkdir -p "$OUT"
M=app/src/main/java/com/fadcam/media
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs \
  $(find tools/jvm-harness/stubs-taketimes -name '*.java' ! -name SystemClock.java) \
  tools/jvm-harness/stubs-screensound/android/os/SystemClock.java tools/jvm-harness/stubs/com/fadcam/FLog.java \
  $M/SoundFeed.java $M/SoundTally.java $M/TakeClock.java $M/HeardClock.java tools/jvm-harness/ScreenSoundTest.java || exit 1
[ -f "$OUT/com/fadcam/media/ScreenSoundTest.class" ] || { echo "nothing was compiled"; exit 1; }
java "-Dtrace=${TRACE:-false}" -cp "$OUT" com.fadcam.media.ScreenSoundTest "$@"
