#!/usr/bin/env bash
# Two quick taps are timed by when the finger lifted, never by when a busy app got to it (source check).
set -u
cd "$(dirname "$0")/../.." || exit 1
python tools/jvm-harness/double_tap_clock_lint.py
