#!/usr/bin/env bash
# STU-F7: a ping-pong clip from a content:// source is baked reversed (through a SAF parameter).
# STU-8ad: the copy is made in pieces (memory stays small); with ffmpeg on the machine, real films are compared frame
# for frame. STU-8ae: a different file at the same path gets its own copy. Negative control: the one-pass bake from
# before STU-8ad must fail.
cd "$(dirname "$0")/../.." || exit 1
for PY in python3 python; do
  "$PY" -c "import sys" >/dev/null 2>&1 || continue
  "$PY" -B tools/jvm-harness/run-reversebake.py || exit 1
  if "$PY" -B tools/jvm-harness/run-reversebake.py --old >/dev/null 2>&1; then
    echo "NEGATIVE CONTROL FAILED: the one-pass bake passed the piece checks"; exit 1
  fi
  echo "negative control: the one-pass bake is rejected"; exit 0
done
echo "no python"; exit 1
