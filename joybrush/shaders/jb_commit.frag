#version 300 es
// jb_commit.frag — a layer tile with the stroke applied (JB-0.07). Premultiplied RGBA.
// Used twice with the same maths: to COMMIT a stroke into a new tile (u_layerOpacity = 1,
// blending off), and to PREVIEW the stroke live on screen (u_layerOpacity = the layer's opacity,
// premultiplied-over blending). Must match RefCanvas.endStroke in the core.
precision highp float;

uniform sampler2D u_layer;     // premultiplied RGBA tile (a 1×1 transparent texture if none)
uniform sampler2D u_stroke;    // stroke buffer, R channel
uniform vec3 u_color;          // brush colour, straight (not premultiplied)
uniform float u_strokeScale;   // opacity for BUILD_UP strokes, 1 for WASH
uniform int u_erase;           // 1 = erase
uniform int u_blend;           // 0 = normal (default), 1 = multiply, 2 = screen (brush v9, VECTOR_RENDER_DESIGN H6); erase wins
uniform int u_rgbaStroke; // 1 = colour-varying watercolor, 0 leaves every existing branch unchanged
uniform int u_smudge;          // >0 = the stroke buffer holds PREMULTIPLIED RGBA carried paint, not a coverage (JB-1.06); 2 = with paint, 3 = a slab unit, 4 = liquify (replaces)
uniform float u_layerOpacity;
uniform int u_coloredStroke;
uniform sampler2D u_colorMoments;
uniform sampler2D u_select;     // SEL-c (H4): R = where this stroke may paint, 0..1 (a paint selection's coverage);
                                // a 1x1 white texture when no selection clips the stroke, so nothing changes

in vec2 v_uv;
out vec4 o_color;

// The layer tile with the stroke applied, as before SEL-c (every branch unchanged).
vec4 applied(vec4 dst) {
    if (u_coloredStroke == 1) {
        float a = texture(u_stroke, v_uv).r * u_strokeScale;
        vec3 sp = texture(u_colorMoments, v_uv).rgb * u_strokeScale;
        if (u_erase == 1) { return dst * (1.0 - a) * u_layerOpacity; }
        vec3 rgb = sp + dst.rgb * (1.0 - a);
        if (u_blend == 1) rgb = sp * dst.rgb + sp * (1.0 - dst.a) + dst.rgb * (1.0 - a);
        if (u_blend == 2) rgb = sp + dst.rgb * (1.0 - sp);
        return vec4(rgb, a + dst.a * (1.0 - a)) * u_layerOpacity;
    }
    if(u_rgbaStroke == 1) {
        vec4 src=texture(u_stroke,v_uv)*u_strokeScale;
        if(u_erase == 1) { return dst*(1.0-src.a)*u_layerOpacity; }
        vec3 rgb=src.rgb+dst.rgb*(1.0-src.a);
        if(u_blend == 1) rgb=src.rgb*dst.rgb+src.rgb*(1.0-dst.a)+dst.rgb*(1.0-src.a);
        if(u_blend == 2) rgb=src.rgb+dst.rgb*(1.0-src.rgb);
        return vec4(rgb,src.a+dst.a*(1.0-src.a))*u_layerOpacity;
    }
    if (u_smudge > 0) {
        // A smudge only moves paint that is already there: where the layer has no alpha the stroke leaves it alone
        // (Smudge Decision 4). The stroke buffer is the accumulated carried paint, so this is "over", masked.
        // Scale all four premultiplied channels, as for an ordinary build-up stroke. Scaling
        // RGB alone would still replace the backdrop at full strength; ignoring this scale
        // made the smudge tool's opacity control ineffective.
        vec4 s = texture(u_stroke, v_uv) * u_strokeScale;
        // 4 = liquify (EVD-h): the stroke tile IS the layer tile read through the warp (jb_liquify_resample.frag).
        if (u_smudge == 4) { return texture(u_stroke, v_uv) * u_layerOpacity; }
        // 3 = a pixel slab's unit (editable lines v1.2): only the carried paint, where the layer under it had paint.
        if (u_smudge == 3) { return dst.a > 0.0 ? s : vec4(0.0); }
        if (u_erase == 1) {
            return dst * (1.0 - s.a) * u_layerOpacity;
        }
        float m = u_smudge == 2 || dst.a > 0.0 ? 1.0 : 0.0;
        return (s * m + dst * (1.0 - s.a * m)) * u_layerOpacity;
    }
    float a = texture(u_stroke, v_uv).r * u_strokeScale;
    vec4 outc = (u_erase == 1) ? dst * (1.0 - a) : vec4(u_color * a, a) + dst * (1.0 - a);
    // The glaze blends: W3C multiply and screen on premultiplied colour, matching RefCanvas.endStroke and
    // render/Blend. Callers that never set u_blend get 0, so the line above is untouched for every existing stroke.
    if (u_erase != 1 && u_blend != 0) {
        vec3 sp = u_color * a;
        vec3 rgb = (u_blend == 1) ? sp * dst.rgb + sp * (1.0 - dst.a) + dst.rgb * (1.0 - a)
                                  : sp + dst.rgb * (1.0 - sp);
        outc = vec4(rgb, a + dst.a * (1.0 - a));
    }
    return outc * u_layerOpacity;
}

void main() {
    vec4 dst = texture(u_layer, v_uv);
    vec4 o = applied(dst);
    // A slab unit is not a layer write: it is never clipped.
    if (u_smudge == 3) { o_color = o; return; }
    // SEL-c: outside the selection the layer stays as it was; a soft lasso edge is a soft clip.
    float sel = texture(u_select, v_uv).r;
    o_color = mix(dst * u_layerOpacity, o, sel);
}
