#!/usr/bin/env bash
# DrawerCoverTest: the pin surface leaves only the drawer's own rectangle to it (Tab S8 sideways fix, 12-10).
# Passes as built and must FAIL with the old edge-only rule planted.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-drawercover
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/puppet/DrawerCover.java \
  tools/jvm-harness/DrawerCoverTest.java || exit 1
java -cp "$OUT" DrawerCoverTest || exit 1
if java -cp "$OUT" DrawerCoverTest fault; then echo "the planted fault was not caught"; exit 1; fi
echo "run-drawercover: OK (fault caught)"
