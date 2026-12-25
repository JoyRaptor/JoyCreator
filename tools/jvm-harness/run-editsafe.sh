#!/usr/bin/env bash
# W1-P014 hunt (12-25): the player's edits are never lost: folder out of reach, chosen late, unreadable, renaming (EditsSafeTest).
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar 2>/dev/null | grep -v sources | head -1)
OUT=tools/jvm-harness/out-editsafe
mkdir -p "$OUT"
SEP=":"; CP="$GSON"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; CP=$(cygpath -w "$GSON");; esac
H=tools/jvm-harness
javac -nowarn -encoding UTF-8 -cp "$CP" -d "$OUT" -sourcepath "$H/heldcopy/stubs${SEP}$H/joybot-bench/shim${SEP}$H/stubs${SEP}studiokit/src/main/java${SEP}app/src/main/java" \
  $H/editsafe/EditsSafeTest.java || exit 1
BAD=0
for t in chosen-late seen-at-once away-then-back unreadable-once other-folder rename-meanwhile; do
  echo "-- $t"
  java -cp "$OUT${SEP}$CP" EditsSafeTest $t || BAD=$((BAD + 1))
done
echo "EditsSafeTest: $((6 - BAD)) passed, $BAD failed"
[ $BAD = 0 ]
