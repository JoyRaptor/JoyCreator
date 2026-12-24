#version 300 es
// Stamp deposition: R = cap * coverage, A = coverage; fixed-function over blending.
precision highp float;

#include "jb_contact.glsl"

layout(location = 0) out vec4 o_color;
layout(location = 1) out vec4 o_colorMoment;
flat in vec4 v_color;
uniform vec3 u_stampBaseColor;
flat in vec4 v_tight;
flat in float v_tightShift;

void main() {
    // Outside the tip's own box the coverage is exactly 0 (jb_dab.vert, jb_tightBox). Asked at the centre of the 2 x 2 block
    // the pixel shares its derivatives with, so all four answer alike.
    vec2 block = (floor(gl_FragCoord.xy * 0.5) * 2.0 + 1.0) / (u_scale > 0.0 ? u_scale : 1.0) + (u_tileOrigin - v_dabCentre);
    if (max(abs(dot(block, v_tight.xy) + v_tightShift), abs(dot(block, v_tight.zw))) > 1.0) discard;
    float d = jb_contactCoverage();
    float capCoverage = v_cap * d;
    o_color = vec4(capCoverage, 0.0, 0.0, d);
    vec3 ink = v_color.a > 0.5 ? v_color.rgb : u_stampBaseColor;
    // Both outputs blend with UN-CAPPED coverage d; original R remains the final opacity.
    o_colorMoment = vec4(ink * capCoverage, d);
}
