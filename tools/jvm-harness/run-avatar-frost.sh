# SheetFrostTest: the sheet frost where the window cannot blur (checklist 19). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-frost.sh   (planted fault: FAULT=noblur)
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-frost
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/RoomLook.java app/src/main/java/cc/joycreator/avatar/ui/FrostBlur.java tools/jvm-harness/SheetFrostTest.java || exit 1
java -Dfault="${FAULT:-}" -cp "$OUT" SheetFrostTest
