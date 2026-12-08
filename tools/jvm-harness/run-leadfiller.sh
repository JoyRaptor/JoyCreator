#!/usr/bin/env bash
# STU-4: a single frame saved past the first item keeps the canvas size (lead filler). See lead_filler_size_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/lead_filler_size_lint.py
