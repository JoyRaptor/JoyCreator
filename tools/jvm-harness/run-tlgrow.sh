#!/usr/bin/env bash
# P045: things that grow along the letters (mushrooms, grass tufts, frost crystals) as rooted particles.
# Compiles the shared particle shaders (phone and look book use the same files) and checks the wiring.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/assets/textlab/shaders
grep -q 'bool rooted = kind >= 6 && kind <= 11;' $S/particle.vert || { echo "FAIL: the new kinds are not rooted"; exit 1; }
for f in mushIn grassIn frostIn; do grep -q "float $f(" $S/particle.frag || { echo "FAIL: particle.frag has no $f"; exit 1; }; done
grep -q 'kind >= 9 && kind <= 11' $S/particle.frag || { echo "FAIL: particle.frag never draws the new kinds"; exit 1; }
echo "ok   mushrooms, grass and frost are rooted kinds 9-11"
G=$(ls "$HOME"/AppData/Local/Android/Sdk/ndk/*/shader-tools/*/glslc* 2>/dev/null | head -1)
if [ -n "$G" ]; then
  T=tools/jvm-harness/out-tlgrow; mkdir -p $T
  for st in vert frag; do
    { printf '#version 310 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n'; cat $S/common.glsl; printf '\n'; cat $S/particle.$st; } > $T/p.$st
    "$G" --target-env=opengl -fshader-stage=$st -fauto-bind-uniforms -fauto-map-locations -o $T/p.$st.spv $T/p.$st || { echo "FAIL: particle.$st does not compile"; exit 1; }
  done
  echo "ok   particle.vert and particle.frag compile"
else
  echo "skip shader compile (no glslc)"
fi
