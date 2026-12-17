#version 300 es
// jb_liquify_dab.frag - one liquify dab composed into a tile's displacement field (EVD-h). Drawn with jb_tile.vert over the
// tile (scissored to the dab), into a scratch texture; the neighbours u_n.. are the field BEFORE this dab.
// D'(p) = d(p) + D(p - d(p)), capped at u_cap. CPU twin: core Liquify.Field.dab (keep the two in step).
precision highp float;

#include "jb_neighbours.glsl"

uniform vec4 u_dab;     // centre x, y (doc px), radius, amount 0..1
uniform vec2 u_step;    // push: the pen's step since the last dab (doc px)
uniform int u_mode;     // 0 push, 1 pinch, 2 bloat (Liquify.modeCode)
uniform float u_cap;    // the farthest read, doc px

in vec2 v_uv;
out vec4 o_color;

void main() {
    vec2 p = u_tileOrigin + v_uv * u_tileSize;
    vec2 r = p - u_dab.xy;
    float t = 1.0 - dot(r, r) / (u_dab.z * u_dab.z);
    float f = t > 0.0 ? t * t * clamp(u_dab.w, 0.0, 1.0) : 0.0;
    vec2 d = u_mode == 1 ? -0.08 * r * f : (u_mode == 2 ? 0.08 * r * f : u_step * f);
    vec2 n = d + jb_neighbour(p - d).rg;
    float l = length(n);
    if (l > u_cap) n *= u_cap / l;
    o_color = vec4(n, 0.0, 1.0);
}
