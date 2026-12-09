#!/usr/bin/env bash
# W1-P021 CleanAudioAlignTest: a denoise / fix bake keeps every cut and transcript word on the source clock.
cd "$(dirname "$0")/../.." || exit 1
for PY in python3 python; do "$PY" -c "import sys" >/dev/null 2>&1 && exec "$PY" tools/jvm-harness/run-cleanalign.py; done
echo "no python"; exit 1
