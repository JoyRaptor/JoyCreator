#!/usr/bin/env bash
# RenameLinksTest: LIB-m3, a Library rename carries every saved mention of the file (Studio, TextLab, VisLab, folder copies).
#   bash tools/jvm-harness/run-renamelinks.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
OUT=tools/jvm-harness/out-renamelinks
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -cp "$GSON" -d "$OUT" \
  app/src/main/java/com/fadcam/joyfolder/studio/RenameLinks.java \
  tools/jvm-harness/RenameLinksTest.java || exit 1
[ -f "$OUT/RenameLinksTest.class" ] || { echo "no RenameLinksTest class - the compile did not run"; exit 1; }
# Git Bash: a classpath with a Windows jar path goes through an @file, or java misses the jar (as run-adjust.sh)
RUNARGS="$OUT/run.args"
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$RUNARGS"
java @"$RUNARGS" RenameLinksTest
