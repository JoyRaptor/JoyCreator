#!/usr/bin/env bash
# P101 fewer themes (migration of the seven cut themes) and P094 theme packs (parsing, validation, id clashes).
# com.fadcam.ui.theme's core (ThemeChoices, ThemeColors, ThemeSpec, ThemeShelf) is android-free apart from gson.
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-themes
rm -rf "$OUT"; mkdir -p "$OUT"
T=app/src/main/java/com/fadcam/ui/theme
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi
# @argfiles with ';' (as run-templates.sh): MSYS mangles a bare ';' class path; the cloud's linux shims swap it for ':'.
ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT"; printf -- '-cp "%s"\n' "$GSON"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$GSON" > "$RUNARGS"

javac @"$ARGS" "$T/ThemeChoices.java" "$T/ThemeColors.java" "$T/ThemeSpec.java" "$T/ThemeShelf.java" \
  tools/jvm-harness/ThemesTest.java || exit 1
[ -f "$OUT/ThemesTest.class" ] || { echo "no ThemesTest class: the compile did not run"; exit 1; }
java @"$RUNARGS" ThemesTest || exit 1
