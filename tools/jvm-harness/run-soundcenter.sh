#!/usr/bin/env bash
# STU-4: a sound-only project's ruler lines up with the playhead from the start. See sound_only_center_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/sound_only_center_lint.py
