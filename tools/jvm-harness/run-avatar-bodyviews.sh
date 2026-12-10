#!/usr/bin/env bash
# BodyViewsTest: a further body angle by picture (AVA-d). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-bodyviews.sh            # the checks
#         bash tools/jvm-harness/run-avatar-bodyviews.sh --proof    # plant each fault, expect a FAIL for every one
set -u
cd "$(dirname "$0")/../.." || exit 1

if [ "${1:-}" = "--proof" ]; then
  exec python -B tools/jvm-harness/avatar_bodyviews_plants.py
fi

OUT=${BODYVIEWS_OUT:-tools/jvm-harness/out-avatar-bodyviews}
V=app/src/main/java/cc/joycreator/avatar/file/BodyViews.java
PL=${BODYVIEWS_PLANT_DIR:-}
[ -n "$PL" ] && [ -f "$PL/BodyViews.java" ] && V=$PL/BodyViews.java
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/BodyAngles.java \
  "$V" \
  tools/jvm-harness/BodyViewsTest.java || exit 2
java -Djava.awt.headless=true -cp "$OUT" BodyViewsTest
