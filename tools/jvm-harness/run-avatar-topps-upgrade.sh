#!/usr/bin/env bash
# ToppsUpgradeTest (TOPPS-1): the shipped Topps is the owner's repaired pilot Topps; an unchanged folder copy of the old one opens
# as him, a changed copy as it is. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-topps-upgrade.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-topps-upgrade
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/ToppsUpgrade.java \
  tools/jvm-harness/ToppsUpgradeTest.java || exit 1
java -Xmx1g -Djava.awt.headless=true -cp "$OUT" ToppsUpgradeTest
