#version 300 es
// jb_wet_regrid.frag: the wet sheet's water moved between its full-detail grid and the 2 x 2 px coarse one
// (MediaLayerEngine.takeState, W1-MEDa "coarse while running").
//
// Going coarse each cell is the mean of its four pixels; going fine each pixel takes its cell's value: no water or pigment is
// made or lost either way. Every texel is addressed here by hand, so nothing hangs on how a driver filters 32-bit floats.
//
// Drawn with jb_media_quad.vert over the whole target.
precision highp float;
precision highp int;

uniform sampler2D u_a;      // the water: depth, saturation, wet age, -
uniform sampler2D u_b;      // the pigment in it
uniform int u_down;         // 1: fine to coarse; 0: coarse to fine

in vec2 v_docPx;
in vec2 v_layerPx;
layout(location = 0) out vec4 o_a;
layout(location = 1) out vec4 o_b;

vec4 mean4(sampler2D t, ivec2 q) {
    ivec2 m = textureSize(t, 0) - 1;   // an odd sheet's last cell has fewer pixels: its edge pixels again
    return 0.25 * (texelFetch(t, min(q, m), 0) + texelFetch(t, min(q + ivec2(1, 0), m), 0)
                 + texelFetch(t, min(q + ivec2(0, 1), m), 0) + texelFetch(t, min(q + ivec2(1, 1), m), 0));
}

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    if (u_down == 1) {
        o_a = mean4(u_a, c * 2);
        o_b = mean4(u_b, c * 2);
    } else {
        o_a = texelFetch(u_a, c / 2, 0);
        o_b = texelFetch(u_b, c / 2, 0);
    }
}
