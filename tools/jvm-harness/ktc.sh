#!/usr/bin/env bash
# Plain Kotlin compile + run on the PC without Gradle (DOC-1, 2026-12-10): uses the Kotlin compiler jars already in
# the Gradle cache. For pure Kotlin (commonMain code + a main() test), like the javac harnesses beside it.
# Usage:  bash tools/jvm-harness/ktc.sh <out-dir> <MainClass> <file.kt|dir>...
set -u
OUT="$1"; MAIN="$2"; shift 2
M="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
V=2.2.10
pick() { find "$M/$1" -name "$2" ! -name '*sources*' 2>/dev/null | head -1; }
COMP=$(pick org.jetbrains.kotlin/kotlin-compiler-embeddable/$V "kotlin-compiler-embeddable-$V.jar")
STD=$(pick org.jetbrains.kotlin/kotlin-stdlib/$V "kotlin-stdlib-$V.jar")
SCR=$(pick org.jetbrains.kotlin/kotlin-script-runtime/$V "kotlin-script-runtime-$V.jar")
DMN=$(pick org.jetbrains.kotlin/kotlin-daemon-embeddable/$V "kotlin-daemon-embeddable-$V.jar")
REF=$(pick org.jetbrains.kotlin/kotlin-reflect/$V "kotlin-reflect-$V.jar")
ANN=$(pick org.jetbrains/annotations/13.0 "annotations-13.0.jar")
TRV=$(pick org.jetbrains.intellij.deps/trove4j "trove4j-1.0.20200330.jar")
CRT=$(pick org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0 "kotlinx-coroutines-core-jvm-1.8.0.jar")
for j in "$COMP" "$ANN" "$REF" "$STD" "$SCR" "$DMN" "$TRV"; do [ -n "$j" ] || { echo "ktc: a Kotlin $V compiler jar is missing from the Gradle cache" >&2; exit 2; }; done
S=":"; W() { printf '%s' "$1"; }
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) S=";"; W() { cygpath -w "$1"; } ;; esac
COMP=$(W "$COMP"); REF=$(W "$REF"); ANN=$(W "$ANN"); STD=$(W "$STD"); SCR=$(W "$SCR"); DMN=$(W "$DMN"); TRV=$(W "$TRV"); [ -n "$CRT" ] && CRT=$(W "$CRT")
mkdir -p "$OUT"
java -cp "$COMP$S$ANN$S$REF$S$STD$S$SCR$S$DMN$S$TRV${CRT:+$S$CRT}" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-reflect -no-stdlib -nowarn -jvm-target 17 -cp "$STD" -d "$OUT" "$@" || exit 1
java -cp "$(W "$OUT")$S$STD" "$MAIN"
