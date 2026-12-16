// License: MIT
// Author: Joy Creator
// PushLeftSlide (STU-1m, 12-16): the old clip slides out to the left as the new clip slides in from the right, side by side. Nothing is squeezed: both pictures keep their size.
// The squeeze version is PushLeft.glsl (old projects keep it; a transition's Slide / Squeeze choice picks).
// GL texture coordinates grow upwards (uv.y = 0 is the bottom of the picture).

vec4 transition(vec2 uv) {
  if (progress <= 0.001) return getFromColor(uv);
  if (progress >= 0.999) return getToColor(uv);
  if (uv.x < 1.0 - progress) return getFromColor(vec2(uv.x + progress, uv.y));
  return getToColor(vec2(uv.x - (1.0 - progress), uv.y));
}
