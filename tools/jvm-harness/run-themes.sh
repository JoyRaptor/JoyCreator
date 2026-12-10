#!/usr/bin/env bash
# P101 fewer themes (migration of the seven cut themes) and P094 theme packs (parsing, validation, id clashes).
# com.fadcam.ui.theme's core is android-free.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-themes
rm -rf "$OUT"; mkdir -p "$OUT"
T=app/src/main/java/com/fadcam/ui/theme

javac -nowarn -encoding UTF-8 -d "$OUT" "$T/ThemeChoices.java" tools/jvm-harness/ThemesTest.java || exit 1
[ -f "$OUT/ThemesTest.class" ] || { echo "no ThemesTest class: the compile did not run"; exit 1; }
java -cp "$OUT" ThemesTest || exit 1
