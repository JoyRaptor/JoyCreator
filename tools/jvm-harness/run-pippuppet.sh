#!/usr/bin/env bash
# P010 stage 2: pins on a VIDEO picture-in-picture clip, the pure half (PipPuppetFrameTest).
# The frame's outline is its rectangle; everything after it is the picture path's own
# PuppetRingMesh (triangles, weights, budget, pose carried across a rebuild). Off device, seconds.
#
# Usage:  bash tools/jvm-harness/run-pippuppet.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi

OUT=tools/jvm-harness/out-pippuppet
rm -rf "$OUT"; mkdir -p "$OUT"

# @argfile: a semicolon classpath as a bare argument is mangled by MSYS path conversion.
ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$GSON";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/PipPuppetFrameTest.java || exit 1
[ -f "$OUT/PipPuppetFrameTest.class" ] || { echo "no PipPuppetFrameTest class: the compile did not run"; exit 1; }

# The shared outline-to-puppet half must stay platform-free: it is what the picture AND the
# video path build through, and this harness is its only off-device proof.
if grep -nE "^import (android|androidx)" app/src/main/java/com/fadcam/ui/faditor/puppet/PuppetRingMesh.java; then
  echo "FAIL: a platform import leaked into PuppetRingMesh"
  exit 1
fi

java @"$RUNARGS" PipPuppetFrameTest
