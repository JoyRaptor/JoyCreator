// License: MIT
// Author: Joy Creator
// WipeDownReveal (STU-1m, 12-16): an edge moves from the top to the bottom; behind it the new clip shows where it stands. Nothing is squeezed: both pictures keep their size.
// The squeeze version is WipeDown.glsl (old projects keep it; a transition's Slide / Squeeze choice picks).
// GL texture coordinates grow upwards (uv.y = 0 is the bottom of the picture).

vec4 transition(vec2 uv) {
  if (progress <= 0.001) return getFromColor(uv);
  if (progress >= 0.999) return getToColor(uv);
  if (uv.y < 1.0 - progress) return getFromColor(uv);
  return getToColor(uv);
}
