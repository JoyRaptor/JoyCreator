#!/usr/bin/env bash
# ItemRenameTest: what a typed layer name becomes (drawer "Name" action), off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-itemrename
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/model/ItemLabel.java \
  tools/jvm-harness/ItemRenameTest.java || exit 1
java -cp "$OUT" ItemRenameTest
