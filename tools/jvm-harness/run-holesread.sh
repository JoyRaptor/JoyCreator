#!/usr/bin/env bash
# STU-holesread: the tape, the wave and the sound of scrubbing of a film whose recorder lost blocks of its sound.
cd "$(dirname "$0")/../.." || exit 1
for PY in python3 python; do
  "$PY" -c "import sys" >/dev/null 2>&1 || continue
  "$PY" -B tools/jvm-harness/run-holesread.py; exit $?
done
echo "no python"; exit 1
