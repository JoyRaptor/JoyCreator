#!/usr/bin/env bash
# UI-DIALOGS kit arithmetic: seam gap, Joybot clearances, row insets, long labels, screen shapes.
# Plain Java (DialogGeometry and DialogKind import nothing from Android but androidx.annotation, which the stubs give).
# Usage: bash tools/jvm-harness/run-dialogkit.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-dialogkit
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/dialogkit/DialogGeometry.java \
  app/src/main/java/com/fadcam/ui/dialogkit/DialogKind.java \
  tools/jvm-harness/DialogKitGeometryTest.java || exit 1
[ -f "$OUT/DialogKitGeometryTest.class" ] || { echo "no class file — the compile did not run"; exit 1; }
java -cp "$OUT" DialogKitGeometryTest || exit 1
# DLG-b: the resting heat shimmer's arithmetic.
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/dialogkit/RestingHaze.java tools/jvm-harness/DialogKitHazeTest.java || exit 1
java -cp "$OUT" DialogKitHazeTest || exit 1
# Steps 3 and 7 (sheets, TextLab, the JoyBrush bridge), read from the source.
javac -nowarn -encoding UTF-8 -d "$OUT" tools/jvm-harness/DialogKitRoutingTest.java || exit 1
java -cp "$OUT" DialogKitRoutingTest . || exit 1
# W1-P027: Joybot never over words, banner and every dialog type.
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/dialogkit/DialogGeometry.java app/src/main/java/com/fadcam/ui/dialogkit/DialogKind.java tools/jvm-harness/DialogKitJoybotClearTest.java || exit 1
java -cp "$OUT" DialogKitJoybotClearTest . || exit 1
# What the banner says aloud: the message, then its buttons.
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/dialogkit/BannerSpeech.java tools/jvm-harness/DialogKitBannerSpeechTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.dialogkit.DialogKitBannerSpeechTest || exit 1
# How long it stays: by its length, its buttons and what the person has set in Android.
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/dialogkit/BannerTime.java tools/jvm-harness/DialogKitBannerTimeTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.dialogkit.DialogKitBannerTimeTest
