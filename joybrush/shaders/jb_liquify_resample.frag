#version 300 es
// jb_liquify_resample.frag - a liquify stroke tile (EVD-h): the pen-down layer (its 3x3 neighbourhood, u_n..) read through
// this tile's displacement field. Where the field is zero this is the layer's own pixel, so the commit may replace the tile
// whole (jb_commit.frag u_smudge 4). CPU twin: core Liquify.Field.warp.
precision highp float;

#include "jb_neighbours.glsl"

uniform sampler2D u_field;   // RG = doc px the pixel reads from, behind it

in vec2 v_uv;
out vec4 o_color;

void main() {
    vec2 p = u_tileOrigin + v_uv * u_tileSize;
    o_color = jb_neighbour(p - textureLod(u_field, v_uv, 0.0).rg);
}
