#!/usr/bin/env bash
# PanelHeadTest: the panel's head as the pilot's (parity items 17, 18): small map with no dead space, slanted path, one head row.
# Usage:  bash tools/jvm-harness/run-avatar-panelhead.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-panelhead
rm -rf "$OUT"; mkdir -p "$OUT"
SRC="tools/jvm-harness/stubs/android/util/Log.java $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java')
  app/src/main/java/cc/joycreator/avatar/file/Js.java app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java"
for f in MapZones PartPath AngleFeatures; do [ -f "app/src/main/java/cc/joycreator/avatar/ui/$f.java" ] && SRC="$SRC app/src/main/java/cc/joycreator/avatar/ui/$f.java"; done
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/PanelHeadTest.java || exit 1
java -cp "$OUT" PanelHeadTest
