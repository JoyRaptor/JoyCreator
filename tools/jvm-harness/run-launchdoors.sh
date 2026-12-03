#!/usr/bin/env bash
# LaunchDoorsTest: Capture's side-menu doors follow the launch list. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-launchdoors
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/launch/LaunchList.java tools/jvm-harness/LaunchDoorsTest.java || exit 1
java -cp "$OUT" LaunchDoorsTest
