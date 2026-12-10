#!/usr/bin/env bash
# DOC-1 (2026-12-10): the Markdown document engine (joybrush core, package markdoc): parse, layout, scroll, style.
# Plain Kotlin compiler from the Gradle cache (ktc.sh), no Gradle.  Usage:  bash tools/jvm-harness/run-markdoc.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-markdoc.$$
trap 'rm -rf "$OUT"' EXIT
T=joybrush/core/src/commonTest/kotlin/cc/joycreator/joybrush/core/markdoc
bash tools/jvm-harness/ktc.sh "$OUT" MarkDocMainKt joybrush/core/src/commonMain/kotlin/cc/joycreator/joybrush/core/markdoc \
  "$T/MarkDocParseTest.kt" "$T/DocLayoutTest.kt" "$T/DocCssTest.kt" tools/jvm-harness/markdoc
