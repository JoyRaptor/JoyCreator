#!/usr/bin/env bash
# UI-TOPBAR placement rule, off device (plain javac).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-topbar; rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/tools/TopBarRule.java tools/jvm-harness/TopBarRuleTest.java || exit 1
java -cp "$OUT" TopBarRuleTest
