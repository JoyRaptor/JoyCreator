// TV channel: static comes up over the old channel, a white flash hides the change, the new channel rolls and locks in.
// Starts on the old clip untouched and ends on the new one untouched. Joy Creator, 2026-12-25.
// Small numbers only in the noise: a phone's medium precision has about ten bits.
// gl-transitions body: GlTransitionShaderLoader wraps it (uniforms, getFromColor/getToColor, main()).

float tvNoise(vec2 cell) {
  vec2 q = fract(cell * vec2(0.1371, 0.2913));
  q += dot(q, q.yx + 3.37);
  return fract((q.x + q.y) * q.x * 7.13);
}

vec4 transition(vec2 uv) {
  float after = clamp((progress - 0.4) / 0.6, 0.0, 1.0);
  float settle = (1.0 - after) * (1.0 - after);
  float strength = smoothstep(0.0, 0.3, progress) * (1.0 - smoothstep(0.65, 1.0, progress));
  float beat = floor(progress * 24.0);

  // Lines pulled sideways, and the new channel rolling until it locks.
  float row = floor(uv.y * 48.0);
  float pull = (tvNoise(vec2(row, beat)) - 0.5) * 0.09 * strength;
  vec2 at = vec2(clamp(uv.x + pull, 0.0, 1.0), uv.y);
  vec3 picture;
  if (progress < 0.4) {
    picture = getFromColor(at).rgb;
  } else {
    float y = fract(uv.y + settle * 1.5);
    picture = getToColor(vec2(at.x, y)).rgb;
    // The black bar between two pictures of a rolling set.
    picture *= 1.0 - (1.0 - smoothstep(0.0, 0.03, min(y, 1.0 - y))) * smoothstep(0.0, 0.05, settle);
  }

  // Static, in grains a little wider than high, and rolling light and dark lines.
  float grain = tvNoise(vec2(floor(uv.x * 40.0 * ratio) + beat * 3.0, floor(uv.y * 80.0) + beat));
  picture = mix(picture, vec3(grain), strength * 0.55);
  float line = tvNoise(vec2(floor(fract(uv.y + progress * 1.7) * 26.0), 5.0));
  picture = mix(picture, vec3(step(0.5, line)), strength * 0.18);

  // The flash as the channel changes.
  float flash = 1.0 - smoothstep(0.0, 0.14, abs(progress - 0.4));
  return vec4(mix(picture, vec3(1.0), flash * 0.9), 1.0);
}
