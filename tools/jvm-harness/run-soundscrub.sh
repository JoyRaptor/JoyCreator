#!/usr/bin/env bash
# STU-4: a scrub in a sound-only project moves the clock and seeks the sound. See sound_only_scrub_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/sound_only_scrub_lint.py
