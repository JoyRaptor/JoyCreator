#!/usr/bin/env bash
# How old a Library card and the lobby say a thing is (12-29). The app's own methods are lifted out of LibraryFormat and
# LobbyFragment and run against small stand-ins for Android (oldages/). Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-oldages.$$
trap 'case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; esac' EXIT
mkdir -p "$OUT/src/com/fadcam/ui/library" "$OUT/src/com/fadcam/ui/lobby" "$OUT/classes" || exit 1
A=app/src/main/java

# lift <file> <method names>: each method whole, from its first line to the brace that closes it
lift() {
  awk -v start="^    [a-z ]*String ($2)[(].*[{]" '
    !on && $0 ~ start { on = 1 }
    on { line = $0; gsub(/@NonNull /, "", line); print line; if (line ~ /^    [}]/ || line ~ /[{].*[}]$/) on = 0 }' "$1"
}

# date() is the item sheet's own (LibraryItemSheet); it is the package's alone in the app, so it is opened for the test
CARD=$(lift $A/com/fadcam/ui/library/LibraryFormat.java "ago|day|date" | sed 's/^    static String date/    public static String date/')
case "$CARD" in *" date("*) ;; *) echo "FAIL: LibraryFormat has no date() to test"; exit 1;; esac
grep -q 'LibraryFormat.date(c, it.modified)' $A/com/fadcam/ui/library/LibraryItemSheet.java \
  || { echo "FAIL: the item sheet no longer writes its date with LibraryFormat.date: test what it uses now"; exit 1; }
LOBBY=$(lift $A/com/fadcam/ui/lobby/LobbyFragment.java "ago")
case "$CARD" in *" ago("*) ;; *) echo "FAIL: LibraryFormat has no ago() to test"; exit 1;; esac
case "$LOBBY" in *" ago("*) ;; *) echo "FAIL: LobbyFragment has no ago() to test"; exit 1;; esac

AGO=$A/cc/joycreator/clock/Ago.java
HEAD='import android.content.Context;
import android.text.format.DateUtils;
import com.fadcam.R;
import java.util.concurrent.TimeUnit;'
if [ -f $AGO ]; then HEAD="$HEAD
import cc.joycreator.clock.Ago;"; else AGO=; fi
printf '%s\n' "package com.fadcam.ui.library;" "$HEAD" "public final class LibraryFormat {" "$CARD" "}" \
  > "$OUT/src/com/fadcam/ui/library/LibraryFormat.java"
printf '%s\n' "package com.fadcam.ui.lobby;" "$HEAD" "import com.fadcam.ui.library.LibraryFormat;" "public final class LobbyAges {" \
  "    private Context requireContext() { return new Context(); }" \
  "    private String getString(int id, Object... n) { return requireContext().getString(id, n); }" \
  "    public String say(long when) { return ago(when); }" "$LOBBY" "}" > "$OUT/src/com/fadcam/ui/lobby/LobbyAges.java"

javac -nowarn -encoding UTF-8 --release 11 -d "$OUT/classes" $AGO $(find tools/jvm-harness/oldages "$OUT/src" -name '*.java') \
  tools/jvm-harness/OldAgesTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT/classes" OldAgesTest
