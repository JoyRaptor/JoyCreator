#!/usr/bin/env bash
# STU-8e: speed maths go through PreviewClock, play through the player manager (a ratchet). See tools/check_speed_maths.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/check_speed_maths.py --selftest || exit 1
python -B tools/check_speed_maths.py
