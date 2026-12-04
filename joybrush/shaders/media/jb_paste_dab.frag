#version 300 es
// jb_paste_dab.frag — one step of a paste brush (oil, acrylic, knife) on the canvas: under each pixel the
// brush cell above it and the paint below trade paint. Reads the layer, writes the next (ping-pong over
// the footprint's rectangle). The brush cells are updated by jb_paste_brush.frag from the same rules.
//
//   lay      where the canvas is thinner than the brush leaves it, the cell's paint goes down
//   plough   where it is thicker and still wet, the brush scrapes it up (it goes into that cell)
//   stir     wet paint under a loaded brush is mixed with the brush's paint (volume-weighted, KM)
//   ridges   the brush's sides leave a little more (paint squeezed out), hair runs leave grooves
//   scumble  a nearly empty brush, or a light touch, only catches the high points of what is there
precision highp float;
precision highp int;

#include "media/jb_media_common.glsl"
#include "media/jb_paste.glsl"
#include "media/jb_media_atlas.glsl"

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

// Paper relief + paint body at a LAYER px (the paper bake is at layer resolution).
float surfaceAt(vec2 lp) {
    return jb_fetch(u_paperBake, jb_cellAt(lp, u_targetSize)).b * u_toothMm
         + jb_bilinearL(u_p0, lp).a;
}

// Thick paint heaped and squeezed (OIL-KNIFE ledger E2; u_heap, 0..1, hair brushes): wet paint standing above the brush's
// underside is pushed, not only picked up. It goes ahead at half the brush's travel (IMPaSTo, Baxter et al. 2004: paint
// under a tool moves at half its speed), so a bow wave runs in front of the brush and is left as a heap where it stops; and
// near the brush's sides it is squeezed outward, so a ridge stands along each flank. Its thickness moves with its colour.
// Conservative: what a pixel gives is a function of its own place under the brush and its own paint, and the pixel it goes
// to reads exactly that from it (one bilinear read per direction). Laid on top as it is, it never follows the canvas grain.
// 0 = as before, to the bit. The brush's cells know nothing of it (jb_paste_brush.frag unchanged).
uniform float u_heap;
// Each step a share of the paint above the underside goes ahead by the brush's whole step: on average it moves at half the
// brush's speed, and what the front pushes keeps being pushed, so it gathers into a bow wave.
const float JB_HEAP_AHEAD = 0.85;
const float JB_HEAP_SIDE = 0.4;    // the squeeze outward (times the pressure, more toward the sides)
// The brush's plain outline (no rag, no hair noise) at brush coords: 1 inside, a 1-px edge. Round: its round head.
float jb_heapZone(float a, float b, float pxA, float pxB) {
    float half_ = 1.0;
    if (u_shape < 0.5) {
        float r = min(u_halfW, 0.5 * u_len);
        if (b < r) { float k = (r - b) / max(r, 1e-3); half_ = sqrt(max(0.0, 1.0 - k * k)) * min(1.0, r / max(u_halfW, 1e-3)); }
    }
    return smoothstep(-pxB, pxB, b) * smoothstep(u_len + pxB, u_len - pxB, b) * smoothstep(half_ + pxA, half_ - pxA, abs(a));
}
// The paint that stands above the brush's underside at layer px lp (mm), given its thickness t and openness open.
float jb_heapExcess(vec2 lp, float t, float open) {
    float valley = (1.0 - jb_fetch(u_paperBake, jb_cellAt(lp, u_targetSize)).b) * u_toothMm;
    float under = u_thick * (1.0 - u_scrape * pow(u_pressure, 0.6));   // about what the brush itself leaves (jb_pasteTarget)
    return max(t - valley - under, 0.0) * open;
}
// Of a pixel at brush coords (a, b): the share of its excess pushed ahead (x) and squeezed outward (y) this step.
vec2 jb_heapShare(float a, float b, float pxA, float pxB) {
    float z = u_heap * jb_heapZone(a, b, pxA, pxB);
    vec2 s = z * vec2(JB_HEAP_AHEAD, JB_HEAP_SIDE * u_pressure * smoothstep(0.35, 0.95, abs(a)));
    return s / max(1.0, s.x + s.y);
}
// How far (mm) squeezed paint moves outward in a step: a share of the brush's half-width (PasteFootprint.heapReachMm).
const float JB_HEAP_SIDE_REACH = 0.15;
float jb_heapSideMm() { return max(u_slideMm, JB_HEAP_SIDE_REACH * u_halfW); }
// What reaches the pixel at layer px lp, brush coords (a, b): from just behind it (along the hairs' trail, u_lDir) and from
// just inside it (toward the brush's middle). Returns the volume (mm) in .w and its K and S totals in .rgb of k0 / k1.
void jb_heapIn(vec2 lp, float a, float b, float pxA, float pxB, out vec4 k0, out vec3 k1, out float inOpen) {
    float halfW = max(jb_pasteHalfW(), 1e-3);
    float d = u_slideMm;                                       // mm the pushed paint moves this step (JB_HEAP_AHEAD)
    float dPx = d * u_pxPerMm * u_layerScale;
    k0 = vec4(0.0); k1 = vec3(0.0); inOpen = 0.0;
    // From behind: the pixel d further along the trail.
    vec2 qF = lp + u_lDir * dPx;
    float shF = jb_heapShare(a, b + d, pxA, pxB).x;
    if (shF > 0.0) {
        vec4 q0 = jb_bilinearL(u_p0, qF), q1 = jb_bilinearL(u_p1, qF);
        float v = shF * jb_heapExcess(qF, q0.a, q1.a);
        if (v > 0.0 && q0.a > 1e-6) { k0 += vec4(q0.rgb / q0.a * v, v); k1 += q1.rgb / q0.a * v; inOpen = max(inOpen, q1.a); }
    }
    // From inside: the pixel dS nearer the middle, on this side (squeezed paint lands a share of the brush's width out).
    float dS = jb_heapSideMm();
    float s = a >= 0.0 ? 1.0 : -1.0;
    float aS = a - s * dS / halfW;
    if (aS * s > 0.0) {
        vec2 qS = lp - s * u_wDir * (dS * u_pxPerMm * u_layerScale);
        float shS = jb_heapShare(aS, b, pxA, pxB).y;
        if (shS > 0.0) {
            vec4 q0 = jb_bilinearL(u_p0, qS), q1 = jb_bilinearL(u_p1, qS);
            float v = shS * jb_heapExcess(qS, q0.a, q1.a);
            if (v > 0.0 && q0.a > 1e-6) { k0 += vec4(q0.rgb / q0.a * v, v); k1 += q1.rgb / q0.a * v; inOpen = max(inOpen, q1.a); }
        }
    }
}
// Add what came in to a pixel's paint (totals), and take its openness toward the incoming wet paint's.
void jb_heapAdd(inout vec4 p0, inout vec4 p1, vec4 k0, vec3 k1, float inOpen) {
    if (k0.w <= 0.0) return;
    float t = p0.a;
    p1.a = mix(p1.a, max(p1.a, inOpen), k0.w / max(t + k0.w, 1e-6));
    p0 += k0; p1.rgb += k1;
}
// A pixel under the brush gives its share (capped by what is left after the brush took its pick), then takes what came in.
void jb_heapApply(inout vec4 p0, inout vec4 p1, float give, vec4 k0, vec3 k1, float inOpen) {
    float t = p0.a;
    if (give > 0.0 && t > 1e-6) { float k = 1.0 - min(give, 0.95 * t) / t; p0 *= k; p1.rgb *= k; }
    jb_heapAdd(p0, p1, k0, k1, inOpen);
}

void main() {
    jb_atlasBegin();
    // The cell and its centre, exact (not interpolated): layer px, and the doc px the quad's v_docPx interpolates.
    ivec2 cell = jb_cell();
    vec2 layerPx = jb_fragPx();
    vec2 docPx = u_layerOrigin + layerPx / u_layerScale;
    vec4 p0 = jb_fetch(u_p0, cell);
    vec4 p1 = jb_fetch(u_p1, cell);
    o_p0 = p0; o_p1 = p1;
    vec2 rel = (docPx - u_center) / u_pxPerMm;
    if (u_blade > 0.5) {
        // Rigid blade: paint above its underside comes off onto it; below it, the blade's paint fills up to it.
        float pxB = 1.0 / (u_pxPerMm * u_layerScale);
        float xb, yb;
        float cov = jb_bladeCover(rel, pxB, xb, yb);
        if (cov <= 0.0) return;
        vec4 b0, b1;
        jb_bladeRead(xb, b0, b1);
        float load = b0.a;
        // Soft: wet paint under the blade goes along with it at half its speed (set paint stays). Its colour and its
        // thickness both, so a crossing trails what it crossed.
        if (u_bladeSoft > 0.0) {
            vec2 up = layerPx - u_travel * (u_bladeDrag * u_slideMm * u_pxPerMm * u_layerScale);
            vec4 q0 = jb_bilinearL(u_p0, up), q1 = jb_bilinearL(u_p1, up);
            float m = u_bladeSoft * cov * min(p1.a, q1.a);
            p0 = mix(p0, q0, m); p1.rgb = mix(p1.rgb, q1.rgb, m);
        }
        float t = p0.a;
        float open = p1.a;
        float valley = (1.0 - jb_fetch(u_paperBake, jb_cellAt(layerPx, u_targetSize)).b) * u_toothMm;
        jb_lumpN = jb_bladeLumpAt(docPx / u_pxPerMm);
        float target = jb_bladeTarget(xb, yb, valley, load) + (load > 1e-6 ? jb_bladeChatter(docPx) : 0.0);
        float r = 1.0 - exp(-u_rate * u_slideMm / max(2.0 * jb_bladeHalf(xb), 0.3));
        // A rigid blade moves ALL the paint above its underside as it passes (r for laying is gentler).
        float rPick = jb_bladePick(jb_bladeHalf(xb));
        vec3 Kc = t > 1e-6 ? p0.rgb / t : vec3(0.0);
        vec3 Sc = t > 1e-6 ? p1.rgb / t : vec3(0.0);
        if (t > target) {
            float pick = (t - target) * rPick * cov * max(open, 0.15);   // even set paint gives a little to a blade
            p0.rgb -= Kc * pick; p1.rgb -= Sc * pick; t -= pick;
        } else if (load > 1e-6) {
            vec3 Kb = b0.rgb / load;
            float Sb = b1.r / load;
            float dep = min(target - t, load) * r * cov * jb_bladeReach(t - valley, u_toothMm) * jb_bladeThin(load) * u_bladeLay;
            p0.rgb += Kb * dep; p1.rgb += vec3(Sb * dep);
            open = mix(open, 1.0, dep / max(t + dep, 1e-6));
            t += dep;
        }
        p0.a = max(t, 0.0);
        if (any(isnan(p0)) || any(isnan(p1)) || isnan(open)) return;   // keep the old values (o_p0/o_p1 already set)
        o_p0 = max(p0, vec4(0.0));
        o_p1 = vec4(max(p1.rgb, vec3(0.0)), clamp(open, 0.0, 1.0));
        return;
    }
    float px = 1.0 / (u_pxPerMm * u_layerScale);   // one LAYER px, in mm
    float a = dot(rel, u_wDir) / max(jb_pasteHalfW(), 1e-3);
    float b = dot(rel, u_lDir);
    // The heap (u_heap): what this pixel gives and gets, from the paint as it lay before this step.
    float pxA = px / max(jb_pasteHalfW(), 1e-3);
    vec4 hIn0 = vec4(0.0); vec3 hIn1 = vec3(0.0); float hOpen = 0.0, hOut = 0.0;
    if (u_heap > 0.0) {
        jb_heapIn(layerPx, a, b, pxA, px, hIn0, hIn1, hOpen);
        vec2 sh = jb_heapShare(a, b, pxA, px);
        hOut = (sh.x + sh.y) * jb_heapExcess(layerPx, p0.a, p1.a);
    }
    // Past the brush whatever its rag: leave before the noise (jb_pasteCover would answer 0 after it). Paint pushed out of
    // the brush (the heap) still lands here.
    if (b < -px || b > u_len + px || jb_pasteBeyond(a, pxA)) {
        if (hIn0.w > 0.0) { jb_heapAdd(p0, p1, hIn0, hIn1, hOpen); o_p0 = p0; o_p1 = p1; }
        return;
    }
    a *= 1.0 - jb_pasteRag(docPx);
    u_hairLen = jb_pNoise1((a + 1.0) * 8.0, uint(u_seed) + 41u);
    jb_press = jb_pasteForce(a);
    if (u_ends > 0.5) jb_tip = jb_pasteTip(a);
    float cover = jb_pasteCover(a, b, px / max(jb_pasteHalfW(), 1e-3), px);
    if (cover <= 0.0) {
        if (u_heap > 0.0) { jb_heapApply(p0, p1, hOut, hIn0, hIn1, hOpen); o_p0 = max(p0, vec4(0.0)); o_p1 = vec4(max(p1.rgb, vec3(0.0)), clamp(p1.a, 0.0, 1.0)); }
        return;
    }

    vec4 b0, b1;
    jb_pasteRead(a, b, b0, b1);
    float load = b0.a;
    jb_cap = u_cellCap * jb_pasteProf(jb_pasteDepth(a, b));   // how full a cell this deep holds
    float hair = jb_pasteHair(a, docPx);

    // Scumble: a nearly dry brush, lightly held, only catches the high points. A loaded brush's paint flows
    // into dips and pressure bends the hairs into them, so they fill (they used to stay empty: the owner's
    // "holes that ignore new strokes", 2026-10-06).
    float paperHere = jb_fetch(u_paperBake, cell).b;
    float here = paperHere * u_toothMm + p0.a;
    float o = 8.0 * u_layerScale;
    float sR = surfaceAt(layerPx + vec2(o, 0)), sL = surfaceAt(layerPx - vec2(o, 0));
    float sU = surfaceAt(layerPx + vec2(0, o)), sD = surfaceAt(layerPx - vec2(0, o));
    float around = 0.25 * (sR + sL + sU + sD);
    float fillLoad = clamp(load / max(jb_cap, 1e-6), 0.0, 1.0);
    float give = jb_pasteGive(fillLoad);
    float edgeW = mix(0.02, 0.03, u_fillDips);
    // Lifting off, the dry paint keys to the tooth's faces rising toward the travel (-u_lDir): the surface 3 px ahead minus
    // 3 px behind, from the slope across the four reads above.
    float rise = 0.375 * ((sL - sR) * u_lDir.x + (sD - sU) * u_lDir.y);
    float reach = smoothstep(-edgeW, edgeW, here - around + give - jb_pasteGraze(hair)) * jb_pasteDry(jb_tip, here - around, rise, u_toothMm);
    float c = cover * reach;

    // Pull: the wet paint here takes on the COLOUR of what lay a little way back along the hairs' travel (they trail toward
    // u_lDir, so the travel is the other way), mixed by volume. Its thickness stays exactly as it lies: moved along with
    // the colour, even a quarter of the way a step, every stroke's body lost its ridges and showed the canvas's weave
    // instead (lab sheet oilover, 2026-11-13). Set paint stays where it is.
    if (u_pull > 0.0 && p1.a > 0.0) {
        float far = (0.2 + 0.3 * jb_press) * u_slideMm * u_pxPerMm * u_layerScale;
        vec2 up = layerPx + u_lDir * far;
        vec4 q0 = jb_bilinearL(u_p0, up), q1 = jb_bilinearL(u_p1, up);
        float m = u_pull * cover * min(p1.a, q1.a) * mix(0.55, 1.0, hair);
        float tMix = mix(p0.a, q0.a, m);
        if (tMix > 1.0e-6) {
            float k = p0.a / tMix;
            p0.rgb = mix(p0.rgb, q0.rgb, m) * k;
            p1.rgb = mix(p1.rgb, q1.rgb, m) * k;
        }
    }
    float t = p0.a;
    vec3 Kc = t > 1e-6 ? p0.rgb / t : vec3(0.0);
    vec3 Sc = t > 1e-6 ? p1.rgb / t : vec3(0.0);
    vec3 Kb = load > 1e-6 ? b0.rgb / load : vec3(0.0);
    float Sb = load > 1e-6 ? b1.r / load : 0.0;
    float open = p1.a;

    float valley = (1.0 - paperHere) * u_toothMm;
    float target = jb_pasteRide(jb_pasteTarget(a, load, hair, b, valley, docPx), t, open, fillLoad);
    float r = 1.0 - exp(-u_rate * u_slideMm / max(u_len, 0.2));
    if (target > t) {
        float dep = (jb_pasteFast(target, t, valley) * jb_pasteRateFast() + (target - t - jb_pasteFast(target, t, valley)) * r) * c;
        if (u_cover > 0.0 && t > 1e-6) {
            float w = jb_pasteCoat(dep, t, Sb);
            p0.rgb = mix(Kc, Kb, w) * (t + dep); p1.rgb = mix(Sc, vec3(Sb), w) * (t + dep);
        } else { p0.rgb += Kb * dep; p1.rgb += vec3(Sb * dep); }
        open = mix(open, 1.0, dep / max(t + dep, 1e-6));
        t += dep;
    } else {
        float pick = (t - target) * r * c * open * jb_pastePlough();
        p0.rgb -= Kc * pick; p1.rgb -= Sc * pick;
        t -= pick;
    }
    // Swap: along some hairs the brush's paint goes down and the wet paint there comes up into the brush
    // (same volume both ways). Colours stay separate, as streaks.
    float sw = jb_pasteSwapRate(hair) * r * c * open * smoothstep(0.0, 0.2 * jb_cap, load);
    if (t > 1e-6 && sw > 0.0) {
        float ex = min(sw, 1.0);
        vec3 kv = mix(p0.rgb / t, Kb, ex);
        vec3 sv = mix(p1.rgb / t, vec3(Sb), ex);
        p0.rgb = kv * t; p1.rgb = sv * t;
    }
    // Stir: the wet paint under a loaded brush takes on some of the brush's paint (same thickness).
    float m = u_mix * r * c * open * smoothstep(0.0, 0.2 * jb_cap, load);
    if (t > 1e-6 && m > 0.0) {
        vec3 kv = mix(p0.rgb / t, Kb, m);
        vec3 sv = mix(p1.rgb / t, vec3(Sb), m);
        p0.rgb = kv * t; p1.rgb = sv * t;
    }
    p0.a = max(t, 0.0);
    p1.a = open;
    if (u_heap > 0.0) jb_heapApply(p0, p1, hOut, hIn0, hIn1, hOpen);
    if (any(isnan(p0)) || any(isnan(p1))) return;   // keep the old values (o_p0/o_p1 already set)
    o_p0 = max(p0, vec4(0.0));
    o_p1 = vec4(max(p1.rgb, vec3(0.0)), clamp(p1.a, 0.0, 1.0));
}
