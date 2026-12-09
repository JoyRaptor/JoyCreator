#!/usr/bin/env bash
# Transcript drawer on a sideways phone (12-08). See transcript_home_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/transcript_home_lint.py
