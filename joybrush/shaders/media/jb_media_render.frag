#version 300 es
// jb_media_render.frag — show a media layer on its paper: Kubelka–Munk optics over the paper colour,
// lit by one lamp across the true relief (paper tooth − crush + paint body). Display only; the state
// it reads is never changed here, so the lamp can move and export can choose lit or flat.
precision highp float;
precision highp int;

#include "media/jb_media_common.glsl"
#include "jb_paper.glsl"
#include "media/jb_media_atlas.glsl"
#include "media/jb_media_clip.glsl"

uniform sampler2D u_p0;          // K·X rgb, volume
uniform sampler2D u_p1;          // S·X rgb, openness
uniform sampler2D u_paperState;  // R crush, G dry flake volume V (mm), B Σ V·flake reflectance, A the tinted share of V
uniform sampler2D u_w0;          // water: w (mm), s (capillary saturation)
uniform sampler2D u_w1;          // pigment still in the water: K rgb, S
uniform sampler2D u_inA0;        // brush input the water has not taken in yet (WATER_JOBS_20261021), two buffers:
uniform sampler2D u_inA1;        //   *0 = (dw mm, dK rgb), *1 = (dS, solubility weight)
uniform sampler2D u_inB0;
uniform sampler2D u_inB1;
uniform float u_inputPending;    // 1 while either buffer holds dabs: the look adds them, so a mark shows before the water runs
uniform sampler2D u_paperBake;   // the layer's paper bake: .b = the normalised height paint fills against
uniform sampler2D u_ground;      // the app (u_look = 1): the pixels the media lies on, premultiplied RGBA8 (JB-2.40 §Q1)
uniform vec2 u_targetSize;       // layer size, LAYER px
uniform vec2 u_layerOrigin;      // layerPx = (docPx - origin) * scale
uniform float u_layerScale;
uniform vec2 u_pan;              // screen px of doc origin
uniform float u_zoom;            // screen px per doc px
uniform float u_pxPerMm;
uniform float u_toothMm;
uniform vec3 u_paperColor;       // sRGB
uniform vec3 u_lamp;             // unit vector toward the lamp
uniform float u_relief;          // 0 = flat, 1 = physical relief
uniform float u_sheen;           // graphite sheen on heavy, burnished deposit
uniform float u_capMm;
uniform int u_mode;              // 0 final, 1 paper height, 2 deposit volume, 3 crush
uniform float u_impasto;         // paint relief shown (1 = physical)
uniform float u_look;            // 1: render the app layer's look tile (premultiplied, over its ground, paper removed); 2: the
                                 // paint alone; 3: the paint alone over the bare paper, its ground left out (K26)
                                 // 2: the same paint WITHOUT its ground under it (the wet sheet's overlay, WetSheet: the
                                 //    layer's own pixels are the ground, drawn under it at full resolution by the app)
uniform float u_paperHBot;       // the paper's height percentiles: paint fills the NORMALISED relief (see the
uniform float u_paperHTop;       // bake), so under paint the paper's relief is read on the same scale

out vec4 o_color;

float crushAt(vec2 lp) { return jb_bilinearL(u_paperState, lp).r; }

#ifdef JB_LOOK_SHEET
// The wet sheet's look (WetSheet, tasks/joybrush/specs/WET_SHEET_20261110.md): the paint alone over its ground, one cell of
// the sheet a pixel, drawn flat. The optics of main() below for a layer that holds only watercolour and is shown without
// relief (no pencil flakes, no crush, no paint body to light or to shadow), with every read at the pixel's own cell instead
// of a smoothed one: about a tenth of the texture reads. On the Note 9 the general path cost a big wash 17 ms a frame, as
// much as a whole water step (2026-11-10). What it leaves out is zero on the sheet; the gloss of wet oil is the one thing
// dropped (watercolour's film is far too thin to show it).
#ifdef JB_WET_COARSE
// Coarse water (W1-MEDa): the water lies on cells of 2 x 2 px, so pixel [c]'s own water is at half its address, read smoothly
// between the four cells round it; [slope]: its change over one pixel, from the same four. Read at the pixel's own address it
// was drawn half as far from the sheet's corner and half the size: a grey ghost of the wash above a pale one (Note 9, 2026-12-22).
vec4 sheetWater(sampler2D t, ivec2 c, out vec2 slope) {
    vec2 p = (vec2(c) + 0.5) * 0.5 - 0.5;
    ivec2 i = ivec2(floor(p)), m = textureSize(t, 0) - 1;
    vec2 f = p - vec2(i);
    vec4 v00 = texelFetch(t, clamp(i, ivec2(0), m), 0), v10 = texelFetch(t, clamp(i + ivec2(1, 0), ivec2(0), m), 0);
    vec4 v01 = texelFetch(t, clamp(i + ivec2(0, 1), ivec2(0), m), 0), v11 = texelFetch(t, clamp(i + ivec2(1, 1), ivec2(0), m), 0);
    slope = 0.5 * vec2(mix(v10.r - v00.r, v11.r - v01.r, f.y), mix(v01.r - v00.r, v11.r - v10.r, f.x));
    return mix(mix(v00, v10, f.x), mix(v01, v11, f.x), f.y);
}
vec4 sheetWater(sampler2D t, ivec2 c) { vec2 s; return sheetWater(t, c, s); }
#endif
#ifdef JB_CLIP
void jb_unclipped() {
#else
void main() {
#endif
    ivec2 c = ivec2(gl_FragCoord.xy);
    vec4 p0 = texelFetch(u_p0, c, 0);
    vec4 p1 = texelFetch(u_p1, c, 0);
#ifdef JB_WET_COARSE
    vec2 dW;
    vec4 wa = sheetWater(u_w0, c, dW);
    vec4 wp = sheetWater(u_w1, c);
#else
    vec4 wa = texelFetch(u_w0, c, 0);
    vec4 wp = texelFetch(u_w1, c, 0);
#endif
    if (u_inputPending > 0.5) {
#ifdef JB_WET_COARSE
        vec4 i0 = sheetWater(u_inA0, c) + sheetWater(u_inB0, c);
        vec4 i1 = sheetWater(u_inA1, c) + sheetWater(u_inB1, c);
#else
        vec4 i0 = texelFetch(u_inA0, c, 0) + texelFetch(u_inB0, c, 0);
        vec4 i1 = texelFetch(u_inA1, c, 0) + texelFetch(u_inB1, c, 0);
#endif
        wa.r = max(0.0, wa.r + i0.r);
        wp += vec4(max(i0.gba, 0.0), max(i1.r, 0.0));
    }
    if (p0 == vec4(0.0) && p1 == vec4(0.0) && wa == vec4(0.0) && wp == vec4(0.0)) { o_color = vec4(0.0); return; }
    vec4 ground = texelFetch(u_ground, c, 0);
    vec3 under = ground.rgb + u_paperColor * (1.0 - ground.a);
    // Standing water tilts the light a little (its glint): the water's slope over one cell.
#ifdef JB_WET_COARSE
    dW *= u_layerScale;
#else
    vec2 dW = vec2(texelFetch(u_w0, c + ivec2(1, 0), 0).r - texelFetch(u_w0, c - ivec2(1, 0), 0).r,
                   texelFetch(u_w0, c + ivec2(0, 1), 0).r - texelFetch(u_w0, c - ivec2(0, 1), 0).r) * 0.5 * u_layerScale;
#endif
    vec3 n = normalize(vec3(-dW * u_pxPerMm * 0.35, 1.0));
    float amb = 0.55, dif = 0.45;
    float shade = (amb + dif * max(dot(n, u_lamp), 0.0)) / (amb + dif * u_lamp.z);
    // Wet paper is darker; pigment still floating reads a little deeper than when it has dried.
    vec3 Rg = jb_srgbToLinear(under) * (1.0 - 0.10 * wa.g - 0.06 * smoothstep(0.0, 0.05, wa.r));
    vec3 R = jb_km(p0.rgb + wp.rgb * 1.15, p1.rgb + vec3(wp.a), Rg);
    vec3 hv = normalize(u_lamp + vec3(0.0, 0.0, 1.0));
    float wet = smoothstep(0.004, 0.03, wa.r);
    R += vec3(0.12 * wet * pow(max(dot(n, hv), 0.0), 120.0));
    vec3 final_ = jb_linearToSrgb(R * shade);
    // The least coverage that reproduces this pixel over its ground on the paper colour (as below), without the ground.
    vec3 bg = under;
    vec3 dn = (bg - final_) / max(bg, vec3(1.0e-3));
    vec3 up = (final_ - bg) / max(vec3(1.0) - bg, vec3(1.0e-3));
    float a = clamp(max(max(max(dn.r, dn.g), dn.b), max(max(up.r, up.g), up.b)), 0.0, 1.0);
    vec3 col = a > 1.0e-4 ? clamp((final_ - (1.0 - a) * bg) / a, 0.0, 1.0) : vec3(0.0);
    if (a <= 1.0e-4) a = 0.0;
    o_color = vec4(col * a, a);
}
#else
#ifdef JB_CLIP
void jb_unclipped() {
#else
void main() {
#endif
    vec2 docPx = (gl_FragCoord.xy - u_pan) / u_zoom;
    vec2 lp = (docPx - u_layerOrigin) * u_layerScale;
    jb_atlasBeginAt(ivec2(floor(lp)));
    float lpm = u_pxPerMm * u_layerScale;          // layer px per mm
    if (!jb_insidePx(lp, u_targetSize)) {
        o_color = vec4(0.16, 0.16, 0.17, 1.0);
        return;
    }
    vec4 p0 = jb_bilinearL(u_p0, lp);
    vec4 p1 = jb_bilinearL(u_p1, lp);
#ifdef JB_WET_COARSE
    // Coarse water (COARSE_WATER_20261021): the water and what floats in it, read smoothly from its 2 x 2 pixel cells.
    vec4 wa = jb_bilinearLS(u_w0, lp * 0.5, 7);
    vec4 wp = jb_bilinearLS(u_w1, lp * 0.5, 7);
#else
    vec4 wa = jb_bilinearL(u_w0, lp);
    vec4 wp = jb_bilinearL(u_w1, lp);
#endif
    if (u_inputPending > 0.5) {
        // The brush's water and pigment as the water's first step will take them in (jb_wet_update.frag): a thirsty brush
        // takes water away, never below none.
#ifdef JB_WET_COARSE
        vec4 i0 = jb_bilinearLS(u_inA0, lp * 0.5, 7) + jb_bilinearLS(u_inB0, lp * 0.5, 7);
        vec4 i1 = jb_bilinearLS(u_inA1, lp * 0.5, 7) + jb_bilinearLS(u_inB1, lp * 0.5, 7);
#else
        vec4 i0 = jb_bilinearL(u_inA0, lp) + jb_bilinearL(u_inB0, lp);
        vec4 i1 = jb_bilinearL(u_inA1, lp) + jb_bilinearL(u_inB1, lp);
#endif
        wa.r = max(0.0, wa.r + i0.r);
        wp += vec4(max(i0.gba, 0.0), max(i1.r, 0.0));
    }
    // A flat look does not use the paper's surface vector. Keep the real
    // surface for relief and the height debug view.
    vec4 s = vec4(0.0);
    if (u_relief != 0.0 || u_mode == 1) s = jb_paperSurface(docPx);
    float crush = crushAt(lp);

    if (u_mode == 1) { o_color = vec4(vec3(s.z), 1.0); return; }
    vec4 dry = jb_bilinearL(u_paperState, lp);
    if (u_mode == 2) { o_color = vec4(vec3(1.0 - clamp(dry.g / max(u_capMm, 1e-6), 0.0, 1.0)), 1.0); return; }
    if (u_mode == 3) { o_color = vec4(vec3(1.0 - clamp(crush * 2.0, 0.0, 1.0)), 1.0); return; }
    if (u_mode == 4) { o_color = vec4(clamp(wa.r / 0.3, 0.0, 1.0), clamp(wa.g, 0.0, 1.0), wa.r > 0.002 ? 0.5 : 0.0, 1.0); return; }
    if (u_mode == 6) { o_color = vec4(clamp(p0.rgb / 6.0, 0.0, 1.0), 1.0); return; }
    if (u_mode == 7) { o_color = vec4(clamp(p1.r / 2.0, 0.0, 1.0), p1.a, 0.0, 1.0); return; }
    if (u_mode == 5) { o_color = vec4(vec3(1.0 - clamp(dot(wp.rgb, vec3(0.333)) * 0.5, 0.0, 1.0)), 1.0); return; }

    // The app's layer (u_look = 1) lies on its ground: the pixels the layer had where the media first touched it. The
    // paint is lit over the ground on the paper colour, and a pixel with no media of its own IS the ground, to the bit
    // (JB-2.40 requirement 3; the app renders with u_relief = 0, so nothing else would shade it). The lab has no ground.
    vec4 ground = vec4(0.0);
    vec3 under = u_paperColor;
    if (u_look > 0.5) {
        ground = jb_fetch(u_ground, ivec2(floor(lp)));   // lp >= 0 here in the window build: floor == truncation
        if (u_look > 2.5) ground = vec4(0.0);   // K26: the paint over the bare paper (u_look 3), for its own coverage
        if (p0 == vec4(0.0) && p1 == vec4(0.0) && wa == vec4(0.0) && wp == vec4(0.0) && dry.g == 0.0) {
            o_color = u_look > 1.5 ? vec4(0.0) : ground;
            return;
        }
        under = ground.rgb + u_paperColor * (1.0 - ground.a);
    }

    float T = u_toothMm;
    float k = T * u_pxPerMm;
    // Gradients over ±1 layer px, in units per mm (lpm layer px per mm); crush is in tooth units.
    vec2 dC = vec2(crushAt(lp + vec2(1, 0)) - crushAt(lp - vec2(1, 0)),
                   crushAt(lp + vec2(0, 1)) - crushAt(lp - vec2(0, 1))) * 0.5 * u_layerScale;
#ifdef JB_WET_COARSE
    vec2 dW = vec2(jb_bilinearLS(u_w0, (lp + vec2(1, 0)) * 0.5, 7).r - jb_bilinearLS(u_w0, (lp - vec2(1, 0)) * 0.5, 7).r,
                   jb_bilinearLS(u_w0, (lp + vec2(0, 1)) * 0.5, 7).r - jb_bilinearLS(u_w0, (lp - vec2(0, 1)) * 0.5, 7).r) * 0.5 * u_layerScale;
#else
    vec2 dW = vec2(jb_bilinearL(u_w0, lp + vec2(1, 0)).r - jb_bilinearL(u_w0, lp - vec2(1, 0)).r,
                   jb_bilinearL(u_w0, lp + vec2(0, 1)).r - jb_bilinearL(u_w0, lp - vec2(0, 1)).r) * 0.5 * u_layerScale;
#endif
    // Paint body: its thickness is real relief (mm), lit like the paper.
    vec2 dT = vec2(jb_bilinearL(u_p0, lp + vec2(1, 0)).a - jb_bilinearL(u_p0, lp - vec2(1, 0)).a,
                   jb_bilinearL(u_p0, lp + vec2(0, 1)).a - jb_bilinearL(u_p0, lp - vec2(0, 1)).a) * 0.5 * u_layerScale;
    vec2 gPaper = (s.xy - dC) * k;                       // paper/canvas relief, mm per mm
    vec2 gPaint = dT * u_pxPerMm;                        // paint body, mm per mm
    float bodyHere = smoothstep(0.004, 0.04, p0.a);
    // Under paint, the paper's relief is read from the SAME baked height the paint filled against (same
    // texels, same filtering), so thick paint that fills the weave cancels it exactly and only the paint's
    // own ridges and lumps show. Reading it from the paper texture instead (other filtering, normalised
    // scale ×normK) left the weave showing through thick paint as a grid (v8–v9).
    vec2 dB = vec2(jb_bilinearL(u_paperBake, lp + vec2(1, 0)).b - jb_bilinearL(u_paperBake, lp - vec2(1, 0)).b,
                   jb_bilinearL(u_paperBake, lp + vec2(0, 1)).b - jb_bilinearL(u_paperBake, lp - vec2(0, 1)).b) * 0.5 * u_layerScale;
    vec2 gUnder = (dB - dC) * k;
    vec2 grad = mix(gPaper * u_relief, (gUnder + gPaint) * u_impasto, bodyHere) + dW * u_pxPerMm * 0.35;
    vec3 n = normalize(vec3(-grad, 1.0));
    float amb = 0.55, dif = 0.45;
    float shade = (amb + dif * max(dot(n, u_lamp), 0.0)) / (amb + dif * u_lamp.z);
    if (u_mode == 8) { o_color = vec4(0.5 + 4.0 * grad, 0.5, 1.0); return; }   // debug: the lit slope
    // Soft shadows from thick paint: march toward the lamp; a ridge that rises above the light's line
    // shades this point, softer the farther away it is (penumbra grows with distance).
    // Heights are the paint's TOP (canvas under it + its thickness): paint that fills the weave is thicker in
    // the valleys, and marching on thickness alone shadowed the weave as a grid under thick paint (v8–v9).
    if (u_impasto > 0.0 && u_zoom > 0.15) {
        float t0 = (p0.a + bodyHere * jb_bilinearL(u_paperBake, lp).b * u_toothMm) * u_impasto;
        vec2 ldir = normalize(u_lamp.xy + vec2(1e-6));
        float tanE = u_lamp.z / max(length(u_lamp.xy), 1e-3);
        float lit = 1.0;
        for (int i = 1; i <= 10; i++) {
            float d = float(i * i) * 0.5 + 1.0;                       // doc px, spreading out
            vec2 q = lp + ldir * d * u_layerScale;
            // Up to 51 px away: far reads (jb_bilinearLSFar), the rest of the look is near (the atlas's NEAR build).
            float pq = jb_bilinearLSFar(u_p0, q, JB_SLOT_SHIFT).a;
            float paintHere = smoothstep(0.004, 0.04, pq);
            float tq = (pq + (paintHere > 0.0 ? paintHere * jb_bilinearLSFar(u_paperBake, q, JB_SLOT_SHIFT).b * u_toothMm : 0.0)) * u_impasto;
            float rise = (tq - t0) - d / u_pxPerMm * tanE;            // mm above the light's line
            lit = min(lit, clamp(1.0 - rise / (0.01 + 0.25 * d / u_pxPerMm), 0.0, 1.0));
        }
        shade *= mix(0.55, 1.0, lit);
    }

    // Wet paper is darker; pigment still floating reads a little deeper than when it has dried.
    vec3 Rg = jb_srgbToLinear(under) * (1.0 - 0.10 * wa.g - 0.06 * smoothstep(0.0, 0.05, wa.r));
    vec3 R = jb_km(p0.rgb + wp.rgb * 1.15, p1.rgb + vec3(wp.a), Rg);
    // Dry media: opaque flakes covering the paper by AREA. A little graphite covers a little paper (light
    // grey, soft grain that builds), a full tooth covers nearly all of it (the stick's own dark). Flakes
    // sit on top of transparent washes but are hidden under opaque paint.
    float cover = 1.0 - exp(-dry.g / max(0.18 * u_capMm, 1e-7));
    float flake = dry.g > 1e-8 ? dry.b / dry.g : 0.0;
    // Opaque paint hides the flakes; a coloured pencil's film (StickInk: dry.a mm of it, 1666.7 S per mm) does not, so
    // graphite drawn over coloured pencil still shows (brush lane, 2026-11-14).
    float hide = 1.0 - exp(-0.6 * (max(p1.r - dry.a * 1666.6667, 0.0) + wp.a));
    // A coloured stick's deposit is a pigment film in p0 / p1 (jb_media_apply.frag), already in R: only the graphite
    // share of the deposit shows as flakes. A layer drawn before pencils took colour has none tinted.
    float graphite = 1.0 - clamp(dry.a / max(dry.g, 1e-8), 0.0, 1.0);
    R = mix(R, vec3(flake), cover * (1.0 - hide) * graphite);

    // Heavy graphite on flattened tooth reads silvery: a soft specular from the lamp off the deposit.
    float fill = cover * (1.0 - hide) * graphite;
    vec3 hv = normalize(u_lamp + vec3(0.0, 0.0, 1.0));
    float spec = pow(max(dot(n, hv), 0.0), 24.0);
    R += vec3(u_sheen * fill * fill * (0.35 + 0.65 * clamp(crush * 3.0, 0.0, 1.0)) * (0.25 + spec));

    // Wet oil is glossy: highlights on the ridges while the paint is open.
    float body = smoothstep(0.01, 0.06, p0.a);
    R += vec3(0.08 * body * p1.a * pow(max(dot(n, hv), 0.0), 30.0));
    // Standing water glints.
    float wet = smoothstep(0.004, 0.03, wa.r);
    R += vec3(0.12 * wet * pow(max(dot(n, hv), 0.0), 120.0));
    vec3 final_ = jb_linearToSrgb(R * shade);
    // The app's layer stack (u_look = 1, set by MediaLayerEngine; the lab leaves it 0): the paper is drawn by
    // the app underneath, so hand over only what the media did to its base (the ground on the paper colour), as the
    // least coverage that reproduces this pixel over it (darker or brighter), laid over the ground. Exact over a flat
    // paper colour; the app's own paper relief shows through. core/media/MediaGround.kt is this arithmetic's twin.
    if (u_look > 0.5) {
        vec3 bg = under;
        vec3 dn = (bg - final_) / max(bg, vec3(1.0e-3));
        vec3 up = (final_ - bg) / max(vec3(1.0) - bg, vec3(1.0e-3));
        float a = clamp(max(max(max(dn.r, dn.g), dn.b), max(max(up.r, up.g), up.b)), 0.0, 1.0);
        vec3 c = a > 1.0e-4 ? clamp((final_ - (1.0 - a) * bg) / a, 0.0, 1.0) : vec3(0.0);
        if (a <= 1.0e-4) a = 0.0;
        if (u_look > 1.5) { o_color = vec4(c * a, a); return; }
        o_color = vec4(c * a, a) + ground * (1.0 - a);
        return;
    }
    o_color = vec4(final_, 1.0);
}
#endif

#ifdef JB_CLIP
// SEL-i: the look is not redrawn where the paint selection covers nothing, so it stays the look the layer had there; under
// the selection it is drawn from the clipped state (jb_media_clip.glsl).
void main() {
    if (jb_sel() <= 0.0) discard;
    jb_unclipped();
}
#endif
