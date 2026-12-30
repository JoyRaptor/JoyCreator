#!/usr/bin/env bash
# Two clean-ups of one sound at once share one render, and a stopped or failed one harms nobody (run-audio-bake-race.py). And Studio
# Voice's copy and its "this clip is quiet" are kept over a restart (run-studio-voice-cache.py). On no list until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
command -v ffmpeg >/dev/null 2>&1 || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }
PY=python; "$PY" -c "import sys" >/dev/null 2>&1 || PY=python3
bad=0
"$PY" -B tools/jvm-harness/run-audio-bake-race.py || { echo "FAIL run-audio-bake-race.py"; bad=$((bad+1)); }
"$PY" -B tools/jvm-harness/run-studio-voice-cache.py || { echo "FAIL run-studio-voice-cache.py"; bad=$((bad+1)); }
echo "$((2-bad)) of 2 bake tests passed, $bad failed"
[ "$bad" = 0 ]
