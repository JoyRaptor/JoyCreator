// jb_media_clip.glsl — SEL-i: realistic paint kept inside a paint selection (tasks/jobs/SEL-PAINT_move_copy_paint.md).
// GLSL ES 3.00 functions only: NO #version, NO main. FRAGMENT shaders only, AFTER jb_media_atlas.glsl, and only in a JB_CLIP
// build (MediaProgram's clip twin, made when a stroke is clipped): the unclipped programs are the ones they always were.
//
// u_select is an R8 texture in the very slot layout of the full-resolution atlas (MediaLayerEngine.selectTexture, filled per
// slot as tiles load): how much of each layer pixel the selection covers. A pass that writes state writes, at every texel,
// mix(what that texel held, what the pass made, coverage): exactly what it held where the selection covers nothing (no
// arithmetic on it at all: bit for bit), exactly the pass's result where it covers all, in proportion on a soft edge.
#ifdef JB_CLIP
uniform highp sampler2D u_select;

// The coverage under this fragment. A pass at a coarser shift (coarse water, 7) covers 2 x 2 full pixels a texel: the least
// of them, because writing back spreads the cell over all four (a cell is kept as it was if any of its pixels must be).
highp float jb_sel() {
    highp ivec2 f = ivec2(gl_FragCoord.xy);
    if (u_atlasShift >= JB_SLOT_SHIFT) return texelFetch(u_select, f, 0).r;
    highp int k = 1 << (JB_SLOT_SHIFT - u_atlasShift);
    highp float s = 1.0;
    for (highp int j = 0; j < k; j++) for (highp int i = 0; i < k; i++) s = min(s, texelFetch(u_select, f * k + ivec2(i, j), 0).r);
    return s;
}

// What texture [t] (the pass's input, laid out as its target) holds at this fragment's own texel.
vec4 jb_same(sampler2D t) { return texelFetch(t, ivec2(gl_FragCoord.xy), 0); }

vec4 jb_clip(vec4 was, vec4 now, highp float s) { return s <= 0.0 ? was : (s >= 1.0 ? now : mix(was, now, s)); }
#endif
