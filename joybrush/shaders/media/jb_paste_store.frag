#version 310 es
// jb_paste_store.frag — the work area of jb_paste_blade.comp back onto the canvas, over the box its steps could change.
// JB_STORE_CELLS: the edge's lanes back into the brush's cells instead (a blade uses row 0 only; the other rows are kept).
precision highp float;
precision highp int;
layout(location = 0) out vec4 o_a;
layout(location = 1) out vec4 o_b;
#if defined(JB_STORE_HAIR)
// JB_STORE_HAIR: all of a hair brush's cells after jb_paste_hair.comp's last step, from the bank it wrote.
layout(std430, binding = 3) readonly buffer Steps { vec4 b_cells[1024]; };
uniform int u_bank;
void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    int i = u_bank * 512 + 2 * (c.y * 32 + c.x);
    o_a = b_cells[i]; o_b = b_cells[i + 1];
}
#elif defined(JB_STORE_CELLS)
layout(std430, binding = 3) readonly buffer Steps { vec4 b_cells[128]; };
uniform int u_bank;              // which half holds them (jb_paste_blade.comp)
uniform highp sampler2D u_brush0;
uniform highp sampler2D u_brush1;
void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    o_a = c.y == 0 ? b_cells[u_bank * 64 + c.x] : texelFetch(u_brush0, c, 0);
    o_b = c.y == 0 ? b_cells[u_bank * 64 + 32 + c.x] : texelFetch(u_brush1, c, 0);
}
#else
#include "media/jb_media_common.glsl"
#include "media/jb_media_atlas.glsl"
layout(std430, binding = 0) readonly buffer Canvas { vec4 b_canvas[]; };
uniform ivec4 u_work;
void main() {
    ivec2 c = jb_cell() - u_work.xy;
    int w = c.y * u_work.z + c.x;
    o_a = b_canvas[2 * w];
    o_b = b_canvas[2 * w + 1];
}
#endif
