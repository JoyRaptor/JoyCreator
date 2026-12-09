// License: MIT
// Author: FadCam
// PUSH_UP — old clip slides up out of frame, new clip slides in from the bottom.

// GL texture coordinates grow upwards (uv.y = 0 is the bottom of the picture).

vec4 transition(vec2 uv) {
  if (progress <= 0.001) return getFromColor(uv);
  if (progress >= 0.999) return getToColor(uv);
  float fromHeight = 1.0 - progress;
  float toHeight = progress;
  if (uv.y > toHeight) {
    return getFromColor(vec2(uv.x, (uv.y - toHeight) / fromHeight));
  } else {
    return getToColor(vec2(uv.x, uv.y / toHeight));
  }
}
