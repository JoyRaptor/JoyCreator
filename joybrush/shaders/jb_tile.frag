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

#ifdef JB_HSB
// EVD-c: Select's Adjust colour previewed on lifted paint: hue (degrees), saturation and brightness factors, on the
// straight colour, alpha kept: the same shift the CPU commit makes (core SelectionColour.shiftTiles).
uniform vec3 u_hsb;
vec3 jb_hsbShift(vec3 c) {
    float hi = max(c.r, max(c.g, c.b));
    float delta = hi - min(c.r, min(c.g, c.b));
    float h = 0.0;
    if (delta > 0.0) {
        if (hi == c.r) h = 60.0 * ((c.g - c.b) / delta);
        else if (hi == c.g) h = 60.0 * ((c.b - c.r) / delta + 2.0);
        else h = 60.0 * ((c.r - c.g) / delta + 4.0);
    }
    h = mod(mod(h + u_hsb.x, 360.0) + 360.0, 360.0);
    float s = clamp((hi == 0.0 ? 0.0 : delta / hi) * u_hsb.y, 0.0, 1.0);
    float v = clamp(hi * u_hsb.z, 0.0, 1.0);
    float ch = v * s;
    float x = ch * (1.0 - abs(mod(h / 60.0, 2.0) - 1.0));
    float m = v - ch;
    vec3 rgb;
    if (h < 60.0) rgb = vec3(ch, x, 0.0);
    else if (h < 120.0) rgb = vec3(x, ch, 0.0);
    else if (h < 180.0) rgb = vec3(0.0, ch, x);
    else if (h < 240.0) rgb = vec3(0.0, x, ch);
    else if (h < 300.0) rgb = vec3(x, 0.0, ch);
    else rgb = vec3(ch, 0.0, x);
    return rgb + m;
}
#endif

void main() {
    o_color = texture(u_layer, v_uv) * u_layerOpacity;
#ifdef JB_HSB
    if (o_color.a > 0.0) o_color.rgb = jb_hsbShift(o_color.rgb / o_color.a) * o_color.a;
#endif
#ifdef JB_CLIP
    o_color *= jb_overlaySel(v_doc);
#endif
}
