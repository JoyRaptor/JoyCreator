#version 300 es
// jb_paste_dab.frag — one step of a paste brush (oil, acrylic, knife) on the canvas: under each pixel the
// brush cell above it and the paint below trade paint. Reads the layer, writes the next (ping-pong over
// the footprint's rectangle). The brush cells are updated by jb_paste_brush.frag from the same rules.
//
// The rules are jb_paste_hair.glsl's (hair, the trowel) and jb_paste_blade.glsl's (rigid blades).
precision highp float;
precision highp int;

#include "media/jb_media_common.glsl"
#include "media/jb_paste.glsl"
#include "media/jb_media_atlas.glsl"
#include "media/jb_media_clip.glsl"

uniform sampler2D u_p0;          // K rgb, thickness (mm)
uniform sampler2D u_p1;          // S rgb, openness (wet = movable)
uniform sampler2D u_paperBake;   // .b = paper height
uniform vec2 u_targetSize;
uniform float u_pxPerMm;
uniform float u_toothMm;
uniform vec2 u_layerOrigin;
uniform float u_layerScale;

in vec2 v_docPx;
in vec2 v_layerPx;
layout(location = 0) out vec4 o_p0;
layout(location = 1) out vec4 o_p1;

// How the rules (jb_paste_blade.glsl, jb_paste_hair.glsl) read the canvas: the layer's own planes.
vec4 jb_bladeP0(vec2 lp) { return jb_bilinearL(u_p0, lp); }
vec4 jb_bladeP1(vec2 lp) { return jb_bilinearL(u_p1, lp); }
float jb_bladePaper(vec2 lp) { return jb_fetch(u_paperBake, jb_cellAt(lp, u_targetSize)).b; }
vec4 jb_canvas0(highp ivec2 q) { return jb_fetch(u_p0, jb_clampCell(q, ivec2(u_targetSize))); }
vec4 jb_canvas1(highp ivec2 q) { return jb_fetch(u_p1, jb_clampCell(q, ivec2(u_targetSize))); }
float jb_canvasPaper(highp ivec2 q) { return jb_fetch(u_paperBake, jb_clampCell(q, ivec2(u_targetSize))).b; }
#include "media/jb_paste_blade.glsl"

#include "media/jb_paste_hair.glsl"

#ifdef JB_CLIP
void jb_unclipped() {
#else
void main() {
#endif
    jb_atlasBegin();
    // The cell and its centre, exact (not interpolated): layer px, and the doc px the quad's v_docPx interpolates.
    ivec2 cell = jb_cell();
    vec2 layerPx = jb_fragPx();
    vec2 docPx = u_layerOrigin + layerPx / u_layerScale;
    vec4 p0 = jb_fetch(u_p0, cell);
    vec4 p1 = jb_fetch(u_p1, cell);
    o_p0 = p0; o_p1 = p1;
    if (u_blade > 0.5) {
        if (jb_bladeCanvas(docPx, layerPx, p0, p1)) { o_p0 = p0; o_p1 = p1; }
        return;
    }
    if (jb_hairCanvas(cell, docPx, layerPx, p0, p1)) { o_p0 = p0; o_p1 = p1; }
}

#ifdef JB_CLIP
// SEL-i: the knife's and the brush's paint is laid, pushed and taken up only inside the paint selection (jb_media_clip.glsl).
void main() {
    jb_unclipped();
    highp float s = jb_sel();
    o_p0 = jb_clip(jb_same(u_p0), o_p0, s);
    o_p1 = jb_clip(jb_same(u_p1), o_p1, s);
}
#endif
