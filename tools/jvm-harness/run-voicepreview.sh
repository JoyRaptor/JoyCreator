#!/usr/bin/env bash
# The voice clean-ups whole, with the app's own bake, a real ffmpeg and the real networks: a preview sounds like the full clean-up,
# awkward sound, stopping and killing, loudness that cannot be measured, wind, and a long recording in the memory of a phone.
# By hand: python tools/jvm-harness/run-voicepreview.py <test>. On no list until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
command -v ffmpeg >/dev/null 2>&1 || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }
PY=python; "$PY" -c "import sys" >/dev/null 2>&1 || PY=python3
bad=0
voice() {
  echo "== $1"
  "$PY" -B tools/jvm-harness/run-voicepreview.py "$1"
  case $? in 0|77) ;; *) echo "FAIL $1"; bad=$((bad+1)) ;; esac
}
for t in VoicePreviewTest VoiceEdgesTest VoiceLoudnessTest VoiceAwkwardTest VoiceWindTest; do voice "$t"; done
echo "NOT RUN: a recording of two hours: only ten minutes of it here"
export JC_XMX=256m MINUTES=10 CHAIN=voice_wind
voice VoiceLongTest
echo "$((6-bad)) of 6 voice tests ended well, $bad failed"
[ "$bad" = 0 ]
