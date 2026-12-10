#!/usr/bin/env bash
# TX-n: the drip/splash edge table. Compiles every soften.frag variant the phone builds for a look with drips and
# splashes (the edge pre-pass, each piece with and without the table) and checks the renderer wires the table.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/assets/textlab/shaders
R=app/src/main/java/cc/joycreator/textlab/TextLabRenderer.java
grep -q 'SOFTEN_EDGES_ONLY' $R && grep -q 'SOFTEN_EDGE_TABLE' $R && grep -q '"uEdges"' $R || { echo "FAIL: the renderer does not run the edge table"; exit 1; }
grep -q 'float edgeAt(' $S/soften.frag || { echo "FAIL: soften.frag has no edge table lookup"; exit 1; }
echo "ok   renderer makes the edge table and hands it to the drip and splash passes"
G=$(ls "$HOME"/AppData/Local/Android/Sdk/ndk/*/shader-tools/*/glslc* 2>/dev/null | head -1)
[ -n "$G" ] || { echo "skip shader compile (no glslc)"; exit 0; }
T=tools/jvm-harness/out-tledges; mkdir -p $T
n=0
for defs in "SOFTEN_PARTS SOFTEN_EDGES_ONLY" \
            "SOFTEN_PARTS SOFTEN_WOBBLE_READ SOFTEN_DRIP SOFTEN_SHAPE_ONLY SOFTEN_C_FROM_PREV SOFTEN_EDGE_TABLE" \
            "SOFTEN_PARTS SOFTEN_WOBBLE_READ SOFTEN_SPLASH SOFTEN_SHAPE_ONLY SOFTEN_C_FROM_PREV SOFTEN_EDGE_TABLE" \
            "SOFTEN_PARTS SOFTEN_WOBBLE SOFTEN_DRIP SOFTEN_SPLASH SOFTEN_SHAPE_ONLY" \
            "SOFTEN_BLUR_ONLY" ""; do
  n=$((n+1))
  { printf '#version 310 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n'
    for d in $defs; do printf '#define %s\n' "$d"; done
    cat $S/common.glsl; printf '\n'; cat $S/soften.frag; } > $T/s$n.frag
  "$G" --target-env=opengl -fshader-stage=frag -fauto-bind-uniforms -fauto-map-locations -o $T/s$n.spv $T/s$n.frag \
    || { echo "FAIL: soften.frag does not compile with: $defs"; exit 1; }
done
echo "ok   soften.frag compiles in all $n variants (edge pre-pass, drip/splash with the table, the old way, blur)"
