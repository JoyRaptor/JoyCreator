#!/usr/bin/env bash
# ChipIconsTest: the pilot's icon on every Set up chip that has one, and the pilot's pins (parity item 16).
# Usage:  bash tools/jvm-harness/run-avatar-chipicons.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-chipicons
rm -rf "$OUT"; mkdir -p "$OUT/src"
SRC=""
# ChipIcons is pure Java except applyTo (Android views): compile a copy with that method and what follows cut out
F=app/src/main/java/cc/joycreator/avatar/ui/ChipIcons.java
if [ -f "$F" ]; then
  sed '/    static int applyTo(/,$d' "$F" > "$OUT/src/ChipIcons.java"
  echo "}" >> "$OUT/src/ChipIcons.java"
  SRC="$OUT/src/ChipIcons.java"
fi
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/ChipIconsTest.java || exit 1
java -cp "$OUT" ChipIconsTest
