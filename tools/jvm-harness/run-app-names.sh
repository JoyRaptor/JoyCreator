#!/usr/bin/env bash
# No old FadCam names the user can see, and the Menu switch tells the truth (UI-1). Python only, no Gradle.
# Usage:  bash tools/jvm-harness/run-app-names.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
PY=python3; "$PY" -c pass >/dev/null 2>&1 || PY=python
"$PY" -B tools/check_visible_fadcam.py || exit 1
"$PY" -B tools/check_visible_fadcam_code.py
