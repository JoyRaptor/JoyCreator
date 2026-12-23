#!/usr/bin/env bash
# JoinListTest - AUD-late: a long film's parts are joined where the timeline puts them (its picture fell a frame behind at each join).
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joinlist
rm -rf tools/jvm-harness/out-joinlist; mkdir -p "$OUT"
javac -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/export/JoinList.java tools/jvm-harness/JoinListTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.export.JoinListTest || exit 1
