#!/usr/bin/env bash
# DrawerOwnerTest: STU-8 A-2, an open drawer belongs to what is selected, or it goes.
#   bash tools/jvm-harness/run-drawerowner.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-drawerowner
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/tools/DrawerOwner.java \
  tools/jvm-harness/DrawerOwnerTest.java || exit 1
[ -f "$OUT/DrawerOwnerTest.class" ] || { echo "no DrawerOwnerTest class - the compile did not run"; exit 1; }
java -cp "$OUT" DrawerOwnerTest
