#!/usr/bin/env bash
# W1-P040: Studio letter animations on VisLab Words (VisLetterEdgesTest) + the shader, renderer and pilot wiring.
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "$HOME/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-2*.jar' ! -name '*sources*' 2>/dev/null | sort | tail -1)
[ -n "$GSON" ] || { echo "no gson jar in the Gradle cache"; exit 1; }
OUT=tools/jvm-harness/out-vis-letteredges
rm -rf "$OUT"; mkdir -p "$OUT"
G="$GSON"; SEP=":"
command -v cygpath >/dev/null 2>&1 && { G="$(cygpath -w "$GSON")"; SEP=";"; }
javac -nowarn -encoding UTF-8 -cp "$G" -d "$OUT" -sourcepath "tools/jvm-harness/stubs${SEP}app/src/main/java${SEP}studiokit/src/main/java" \
  tools/jvm-harness/VisLetterEdgesTest.java || exit 1
java -cp "$OUT${SEP}$G" VisLetterEdgesTest || exit 1
V=app/src/main/java/com/fadcam/vislab
grep -q 'LetterEdges.of(adv' $V/words/WordFeed.java || { echo "FAIL: the word feed does not measure its letters"; exit 1; }
grep -q '#define LETTER_IN " + letterIn' $V/gl/VisRenderer.java || { echo "FAIL: the phone renderer ignores Letters arrive"; exit 1; }
grep -q 'uLetterEdges", feed.edgeTexture()' $V/gl/VisRenderer.java || { echo "FAIL: the phone renderer does not bind the letter edges"; exit 1; }
grep -q "LETTER_IN ' + letterIn" tools/vislab-web/vislab-engine.js || { echo "FAIL: the pilot ignores Letters arrive"; exit 1; }
grep -q 'fade \*= arrive(i, uv)' app/src/main/assets/vislab/shaders/words.frag || { echo "FAIL: words.frag does not use arrive()"; exit 1; }
echo "ok   feed, phone renderer, pilot and shader wired"
# every entrance compiles (when the NDK's glslc is here)
G=$(ls "$HOME"/AppData/Local/Android/Sdk/ndk/*/shader-tools/*/glslc* 2>/dev/null | head -1)
if [ -n "$G" ]; then
  T=tools/jvm-harness/out-vis-letteredges
  for li in 0 1 2 3 4 5 6; do
    { printf '#version 310 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n#define WPATH 6\n#define BEHAVIOUR 0\n#define LETTER_STYLE 1\n#define LETTER_IN %s\n' $li
      cat app/src/main/assets/vislab/shaders/common.glsl; printf '\n'; cat app/src/main/assets/vislab/shaders/words.frag; } > $T/w.frag
    "$G" --target-env=opengl -fshader-stage=frag -fauto-bind-uniforms -fauto-map-locations -o $T/w.spv $T/w.frag || { echo "FAIL: words.frag does not compile with LETTER_IN $li"; exit 1; }
  done
  echo "ok   words.frag compiles for all seven Letters arrive choices"
else
  echo "skip shader compile (no glslc)"
fi
