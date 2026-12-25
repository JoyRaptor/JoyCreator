// Mirror wipe: the incoming clip opens from the centre line, up and down alike, as the transition tile draws it.
// Joy Creator, 2026-12-25.
// gl-transitions body: GlTransitionShaderLoader wraps it (uniforms, getFromColor/getToColor, main()).

vec4 transition(vec2 uv) {
  return abs(uv.y - 0.5) < progress * 0.5 ? getToColor(uv) : getFromColor(uv);
}
