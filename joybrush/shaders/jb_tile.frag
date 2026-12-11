#version 300 es
// jb_tile.frag — draws one layer tile on screen (JB-0.07). Premultiplied, blended with
// (ONE, ONE_MINUS_SRC_ALPHA) over the paper and the layers below.
precision highp float;

uniform sampler2D u_layer;
uniform float u_layerOpacity;

in vec2 v_uv;
#ifdef JB_CLIP
in vec2 v_doc;
#endif
out vec4 o_color;
#ifdef JB_CLIP
// SEL-i: the wet sheet's wash kept inside a paint selection: one tile of the selection per draw (GlPaintEngine.drawOverlay
// draws the overlay tile by tile through the selection's tiles), its coverage scaling the whole premultiplied colour, so
// blended (ONE, ONE_MINUS_SRC_ALPHA) the layer is exactly what it was where the selection covers nothing.
uniform highp sampler2D u_select;
uniform highp vec2 u_selOrigin;   // the selection tile's top-left, document px
highp float jb_overlaySel(highp vec2 doc) {
    highp ivec2 t = ivec2(floor(doc - u_selOrigin));
    if (t.x < 0 || t.y < 0 || t.x >= 256 || t.y >= 256) return 0.0;
    return texelFetch(u_select, t, 0).r;
}
#endif

void main() {
    o_color = texture(u_layer, v_uv) * u_layerOpacity;
#ifdef JB_CLIP
    o_color *= jb_overlaySel(v_doc);
#endif
}
