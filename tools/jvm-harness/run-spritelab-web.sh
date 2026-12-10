#!/usr/bin/env bash
# P062: what the web SpriteLab downloads opens on the phone. Runs the web page's own export code in node, then reads
# its files through SpriteSheet.fromJson. See SpriteLabWebSidecarTest.java.
# Usage:  bash tools/jvm-harness/run-spritelab-web.sh [rename-cols|drop-presets|shift-frames]   (a name plants that fault: must FAIL)
set -u
cd "$(dirname "$0")/../.." || exit 1

command -v node >/dev/null || { echo "node is not installed"; exit 1; }
GSON=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi

OUT=tools/jvm-harness/out-spritelab-web
rm -rf "$OUT"; mkdir -p "$OUT/json"

FAULT=""
[ -n "${1:-}" ] && FAULT="--fault=$1"
node tools/spritelab/sidecar_fixture.mjs "$OUT/json" $FAULT || exit 1

ARGS=$(mktemp); RUNARGS=$(mktemp)
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$GSON";
  echo "-sourcepath \"tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java\""; } > "$ARGS"
printf -- '-cp "%s%s%s"\n' "$OUT" "$SEP" "$GSON" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/SpriteLabWebSidecarTest.java || exit 1
[ -f "$OUT/SpriteLabWebSidecarTest.class" ] || { echo "no class file - the compile did not run"; exit 1; }

java @"$RUNARGS" SpriteLabWebSidecarTest "$OUT/json"
