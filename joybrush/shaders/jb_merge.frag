#version 300 es
// jb_merge.frag - one layer tile merged into the layer tile under it so that the picture stays exactly what it was.
// SHARED by the phone and the PC Brush Lab. Premultiplied RGBA in and out. Blending is OFF for this draw.
//
// A blend mode takes its colour from everything beneath the layer, the paper included, not only from the layer it is merged
// into. jb_composite.frag shows, over the picture so far D (what u_seen holds, the lower layer L already in it):
//     T = k*[(1 - da)Cs + da*B(Cd, Cs)] + (1 - k)D        with D = L + (1 - la)*below
// The merged layer M has to look the same over the same "below": M + (1 - ma)*below = T. With ma = k + la(1 - k), as any two
// layers of paint add up, that is
//     M = k*[(1 - da)Cs + da*B(Cd, Cs)] + (1 - k)L
// so M keeps every see-through part see-through. Only the backdrop the blend looks at differs from the plain composite.
// ERASE_BELOW cuts L alone here (a hole through the layers beneath is not something one layer can hold: the app asks first).
precision highp float;

#include "jb_blend.glsl"

uniform sampler2D u_layer;      // the upper layer's tile, premultiplied RGBA8
uniform sampler2D u_seen;       // the picture under it, the lower layer and everything beneath included
uniform sampler2D u_mask;       // the upper layer's mask tile (R = coverage), or 1x1 white
uniform sampler2D u_clipBase;   // the clip base's tile (its ALPHA is the shape), when u_clipped is 1
uniform sampler2D u_clipMask;   // the clip base's own mask tile, or 1x1 white
uniform sampler2D u_into;       // the lower layer's tile alone: what this is merged into
uniform float u_clipped;        // 1 = clipped, 0 = not
uniform float u_layerOpacity;
uniform float u_mode;           // the Studio's mode code 0..25; -1 = ERASE_BELOW

in vec2 v_uv;
out vec4 o_color;

void main() {
    float k = u_layerOpacity * texture(u_mask, v_uv).r;
    if (u_clipped > 0.5) k *= texture(u_clipBase, v_uv).a * texture(u_clipMask, v_uv).r;
    vec4 s = texture(u_layer, v_uv) * k;
    vec4 d = texture(u_seen, v_uv);
    vec4 l = texture(u_into, v_uv);
    if (s.a <= 0.0) { o_color = l; return; }
    if (u_mode < -0.5) { o_color = l * (1.0 - s.a); return; }
    vec3 cs = s.rgb / s.a;
    vec3 cd = d.a > 0.0 ? d.rgb / d.a : vec3(0.0);
    vec3 bl = clamp(blendPix(cd, cs, u_mode), 0.0, 1.0);
    vec3 shown = s.a * ((1.0 - d.a) * cs + d.a * bl);
    o_color = vec4(shown + (1.0 - s.a) * l.rgb, s.a + l.a * (1.0 - s.a));
}
