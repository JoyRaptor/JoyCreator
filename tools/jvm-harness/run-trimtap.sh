#!/usr/bin/env bash
# STU-4 F1: a tap on a trim handle at a cut changes nothing; the clock counts the cut once. See trim_tap_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/trim_tap_lint.py
