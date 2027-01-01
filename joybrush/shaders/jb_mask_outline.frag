#version 300 es
// jb_mask_outline.frag — JB-maskaids: a hairline where a mask goes from showing to hiding, white edged in black, so that it
// reads on any picture. Display only: drawn after the finished picture, never into a layer, an export or a thumbnail.
// u_cover is the mask's coverage as it lies on the screen (R), one texel a pixel. Blended (ONE, ONE_MINUS_SRC_ALPHA).
precision highp float;

uniform sampler2D u_cover;
uniform vec2 u_last;      // the last pixel of u_cover
uniform float u_line;     // the white line's width, px; the black goes one width further on either side

out vec4 o_color;

bool shows(vec2 by) { return texelFetch(u_cover, ivec2(clamp(gl_FragCoord.xy + by, vec2(0.0), u_last)), 0).r >= 0.5; }

/** Whether the mask's edge lies within r pixels of here. */
bool edge(float r) {
    bool here = shows(vec2(0.0));
    for (int i = 0; i < 8; i++) {
        float a = 0.78539816 * float(i);
        if (shows(r * vec2(cos(a), sin(a))) != here) return true;
    }
    return false;
}

void main() {
    if (edge(0.5 * u_line)) o_color = vec4(1.0);
    else if (edge(1.5 * u_line)) o_color = vec4(0.0, 0.0, 0.0, 1.0);
    else discard;
}
