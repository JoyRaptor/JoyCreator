#!/usr/bin/env bash
# STU-8h: no new change to the clip list outside the one edit bracket. See tools/jvm-harness/bracket_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/bracket_lint.py
