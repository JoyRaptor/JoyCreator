#!/usr/bin/env bash
# STU-C6: a text's own effects reach the editor's GL composite. See text_fx_route_lint.py.
set -u
cd "$(dirname "$0")/../.." || exit 1
python -B tools/jvm-harness/text_fx_route_lint.py
