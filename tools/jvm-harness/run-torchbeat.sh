#!/usr/bin/env bash
# FREE-1: our own torch: patterns, the time it goes out, a lamp that refuses. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-torchbeat.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/torch/TorchBeat.java \
  app/src/main/java/cc/joycreator/torch/TorchRun.java \
  tools/jvm-harness/TorchBeatTest.java || exit 1
java -cp "$OUT" TorchBeatTest
