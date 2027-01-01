#!/usr/bin/env bash
# Work-loss audit F5 (2026-11-12): the room a recording needs, when it must stop, and a recording file that
# stays whole when a write fails. The REAL RecordingRoom and FragmentFileWriter. Plain javac, no Gradle.
# Usage:  bash tools/jvm-harness/run-recording-room.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-recroom.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/utils/RecordingRoom.java \
  app/src/main/java/com/fadcam/media/FragmentFileWriter.java \
  app/src/main/java/com/fadcam/media/FileLine.java \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  app/src/main/java/com/fadcam/services/WhatIsIn.java \
  tools/jvm-harness/recroom/WhatIsInTest.java \
  tools/jvm-harness/recroom/FileLineTest.java \
  tools/jvm-harness/recroom/RecordingRoomTest.java || exit 1
java -cp "$OUT" RecordingRoomTest || exit 1
java -cp "$OUT" FileLineTest 2>/dev/null || exit 1
# CAP-shortlost: a take's file goes only when the file itself, read, holds no picture and at most a second of sound.
java -cp "$OUT" com.fadcam.services.WhatIsInTest || exit 1
# SHELL-31: every recorder (camera, screen, front-and-back) refuses, watches and stops.
PY=python3; "$PY" -c pass >/dev/null 2>&1 || PY=python
"$PY" -B tools/check_recorders_watch_room.py
