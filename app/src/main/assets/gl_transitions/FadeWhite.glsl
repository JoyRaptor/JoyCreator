// Dip to white: the outgoing clip fades to white by the half way point, then the incoming clip fades in from it.
// The same dip the transition tiles and cards draw (TransitionRenderer.dip). Joy Creator, 2026-12-09.
// gl-transitions body: GlTransitionShaderLoader wraps it (uniforms, getFromColor/getToColor, main()).

vec4 transition(vec2 uv) {
  vec3 dipColor = vec3(1.0);
  if (progress < 0.5) {
    return vec4(mix(getFromColor(uv).rgb, dipColor, progress / 0.5), 1.0);
  }
  return vec4(mix(getToColor(uv).rgb, dipColor, (1.0 - progress) / 0.5), 1.0);
}
