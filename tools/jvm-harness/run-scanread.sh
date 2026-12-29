#!/usr/bin/env bash
# FREE-1: our own QR and barcode scanner: every kind of code, turned every way, and what is made of its words. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
ZXING=$(ls ~/.gradle/caches/modules-2/files-2.1/com.google.zxing/core/*/*/core-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$ZXING" ] || { echo "no ZXing in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-scanread.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
cp "$ZXING" "$OUT/zxing.jar"
javac -nowarn -encoding UTF-8 -cp "$OUT/zxing.jar" -d "$OUT" \
  app/src/main/java/cc/joycreator/scan/CodeReader.java \
  app/src/main/java/cc/joycreator/scan/CodeWords.java \
  app/src/main/java/cc/joycreator/scan/ScanFolder.java \
  app/src/main/java/cc/joycreator/scan/CodeKind.java \
  tools/jvm-harness/ScanReadTest.java tools/jvm-harness/ScanKeepTest.java || exit 1
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
bad=0
java -cp "$OUT$SEP$OUT/zxing.jar" ScanReadTest || bad=1
java -cp "$OUT$SEP$OUT/zxing.jar" ScanKeepTest || bad=1
exit $bad
