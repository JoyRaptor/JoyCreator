#!/usr/bin/env bash
# ExportSafetyTest: export-safety audit 2026-11-12, off device. The free-space estimate and refusal
# rule (ExportSpace, E15) and the render-cache key following a changed gallery source
# (RenderCacheKeys + its UriStamper, E13). Plain javac, no Gradle. Needs the real org.json (the
# repo's stub throws) and the androidx annotations, both in the Gradle cache.
# Usage:  bash tools/jvm-harness/run-exportsafe.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
JSON=$(find "$HOME/.gradle/caches/modules-2" -name 'json-20240303.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
ANN=$(find "$HOME/.gradle/caches/modules-2" -name 'annotation-jvm-1.8.1.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
# The cloud's app compile never resolves testImplementation jars: fetch the project's own declared versions once
# (org.json is app/build.gradle.kts testImplementation; androidx.annotation the app's own) into a cache folder.
JARS="${JC_HARNESS_JARS:-$HOME/.cache/jc-harness-jars}"
fetch() { mkdir -p "$JARS"; [ -s "$JARS/$2" ] || curl -fsSL --retry 6 --retry-delay 10 --retry-all-errors "$1/$2" -o "$JARS/$2" || { rm -f "$JARS/$2"; return 1; }; echo "$JARS/$2" | sed 's|^/c/|C:/|'; }
[ -n "$JSON" ] || JSON=$(fetch https://repo1.maven.org/maven2/org/json/json/20240303 json-20240303.jar)
[ -n "$ANN" ] || ANN=$(fetch https://dl.google.com/dl/android/maven2/androidx/annotation/annotation-jvm/1.8.1 annotation-jvm-1.8.1.jar)
if [ -z "$JSON" ] || [ -z "$ANN" ]; then echo "org.json or androidx.annotation jar: not in the Gradle cache and could not be fetched"; exit 1; fi
OUT=tools/jvm-harness/out-exportsafe.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
E=app/src/main/java/com/fadcam/ui/faditor/export
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$JSON;$ANN" \
  $E/ExportSpace.java $E/RenderCacheKeys.java app/src/main/java/com/fadcam/ui/faditor/model/SpeedSpan.java \
  tools/jvm-harness/ExportSafetyTest.java || exit 1
java -cp "$OUT;$JSON;$ANN" com.fadcam.ui.faditor.export.ExportSafetyTest
