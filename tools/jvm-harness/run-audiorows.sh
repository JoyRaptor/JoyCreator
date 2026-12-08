#!/usr/bin/env bash
# STU-4 / F3: an added sound is drawn on the timeline at once (sound-only projects included). See audio_rows_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/audio_rows_lint.py
