// License: MIT
// Author: Joy Creator
// PushDownSlide (STU-1m, 12-16): the old clip slides out of the bottom as the new clip slides in from the top, one above the other. Nothing is squeezed: both pictures keep their size.
// The squeeze version is PushDown.glsl (old projects keep it; a transition's Slide / Squeeze choice picks).
// GL texture coordinates grow upwards (uv.y = 0 is the bottom of the picture).

vec4 transition(vec2 uv) {
  if (progress <= 0.001) return getFromColor(uv);
  if (progress >= 0.999) return getToColor(uv);
  if (uv.y < 1.0 - progress) return getFromColor(vec2(uv.x, uv.y + progress));
  return getToColor(vec2(uv.x, uv.y - (1.0 - progress)));
}
