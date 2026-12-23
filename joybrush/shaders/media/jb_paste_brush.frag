#version 300 es
// jb_paste_brush.frag — one step of a paste brush, the brush's side of the trade. One fragment per brush
// cell (32 lanes × 8 depths). The cell reads the canvas under it and applies the SAME rules as
// jb_paste_dab.frag from the other side: what it lays, it loses; what it ploughs up, it carries; wet paint
// it stirs dirties it. Then paint wicks slowly between neighbouring cells, mostly from the tip up toward
// the belly, so colour picked up at the tips spreads into the brush and shows when the belly is pressed
// or tilted down later. The brush keeps this state between strokes until it is cleaned or reloaded.
precision highp float;
precision highp int;

#include "media/jb_media_common.glsl"
#include "media/jb_paste.glsl"
#include "media/jb_media_atlas.glsl"

uniform sampler2D u_p0;
uniform sampler2D u_p1;
uniform sampler2D u_paperBake;
uniform vec2 u_layerSize;        // the LAYER's size (for clamping canvas reads)
uniform float u_pxPerMm;
uniform float u_toothMm;
uniform vec2 u_layerOrigin;
uniform float u_layerScale;
uniform sampler2D u_ground;      // the layer's own pixels where the paint first touched it (premultiplied; P034)

layout(location = 0) out vec4 o_b0;
layout(location = 1) out vec4 o_b1;

// How the rules (jb_paste_blade.glsl, jb_paste_hair_cells.glsl) read the canvas: the layer's own planes.
vec4 jb_bladeP0(vec2 lp) { return jb_bilinearL(u_p0, lp); }
vec4 jb_bladeP1(vec2 lp) { return jb_bilinearL(u_p1, lp); }
float jb_bladePaper(vec2 lp) { return jb_fetch(u_paperBake, jb_cellAt(lp, u_layerSize)).b; }
vec4 jb_ground(vec2 lp) { return jb_bilinearL(u_ground, lp); }
#include "media/jb_paste_hair_cells.glsl"
#include "media/jb_paste_blade.glsl"

void main() {
    ivec2 cell = ivec2(gl_FragCoord.xy);
    vec4 b0 = texelFetch(u_brush0, cell, 0);
    vec4 b1 = texelFetch(u_brush1, cell, 0);

    if (u_blade > 0.5) {
        // Rigid blade: only row 0 is used; each lane is a stretch of the edge. It gains what it scrapes off
        // above its underside and gives paint into the lows below it (mirror of jb_paste_dab.frag).
        if (cell.y != 0 || u_active < 0.5) { o_b0 = b0; o_b1 = b1; return; }
        jb_bladeLane(cell.x, b0, b1);
        o_b0 = b0; o_b1 = b1;
        return;
    }
    jb_hairCell(cell, b0, b1);
    o_b0 = b0; o_b1 = b1;
}
