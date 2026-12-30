// Radial: the incoming clip shows inside a circle that grows from the middle, as the transition tile draws it.
// The sweep round the middle is still there under More effects (Radial Wipe). Joy Creator, 2026-12-25.
// gl-transitions body: GlTransitionShaderLoader wraps it (uniforms, getFromColor/getToColor, main()).

vec4 transition(vec2 uv) {
  vec2 shape = vec2(ratio, 1.0);
  return length((uv - 0.5) * shape) < length(shape) * progress ? getToColor(uv) : getFromColor(uv);
}
