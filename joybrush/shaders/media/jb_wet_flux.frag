#version 300 es
// jb_wet_flux.frag — surface water, step 1 of 2: how much water leaves each cell toward each neighbour.
// A virtual-pipe shallow-water model (NOT lattice Boltzmann: MEDIA_ENGINE_PLAN §1.2 patent guard).
// The water surface is paper relief + water depth, so water runs downhill along the paper's own trenches
// and pools in its valleys. Viscosity is how much of last step's flow survives.
//
// Pinning (surface tension at a wet front): water does not advance into DRY paper unless it is pushed
// harder than the front can hold. Damp paper (capillary water s) barely holds it, so a wash creeps into
// damp paper (wet-in-wet, blooms) and stops crisp on dry paper. The hold varies with the paper, so fronts
// are ragged like a real edge.
precision highp float;
precision highp int;

#include "media/jb_media_common.glsl"
#include "media/jb_media_atlas.glsl"


uniform sampler2D u_w0;       // w (mm), s (0..1 capillary saturation), wet age, -
uniform sampler2D u_flux;     // outflow L, R, D, U (mm per second, per cell)
uniform sampler2D u_paperBake;// .b = height 0..1, .a = E[h²]
uniform sampler2D u_fluidBake;// absorbency, fibre direction (signed), capacity
uniform sampler2D u_waterBake;// R = paper height smoothed to fibre scale; (fibre build) G = how far the cell lies on a fibre
uniform sampler2D u_p0;       // the layer's paint: .a = body thickness (mm), terrain the water runs over
uniform float u_filmMm;       // below this depth a film clings: viscous drag ∝ 1/depth², so thin water barely moves
uniform float u_dt;
uniform float u_toothMm;
uniform float u_flow;         // how hard a height difference pushes water (1/s)
#ifdef JB_WET_FIBRES
// The paper's fibres (PaperFibres, owner 2026-11-17). Built in only while that switch is on: without the define this file
// is the water as it always was, to the byte.
uniform float u_fibre;        // how much faster the paper draws water along its fibres than across them (the paper's
                              // anisotropy; times the fluid map's coherence at each spot)
uniform float u_bleed;        // the capillary pull (cells² per second): how fast thirsty paper draws in the water of a wet
                              // edge beside it (the paper's absorbency, less its sizing; 0 on a paper sized shut)
uniform float u_bleedFilmMm;  // the pull feeds paper that holds less than this film of water it drew in before ...
uniform float u_bleedThinMm;  // ... or less than this of any other water; deeper water is the levelling's
uniform float u_bleedFelt;    // the felt between fibres draws at this share of a fibre's pace
uniform float u_bleedShare;   // the most of the difference between two cells that the paper draws across in one step
uniform float u_fibreForceOn; // bench: 1 = every fibre at one angle, given as cos and sin of TWICE it
uniform float u_fibreForceC;
uniform float u_fibreForceS;
#endif
uniform float u_keep;         // fraction of flow kept from the last step (viscosity: watery → near 1)
uniform float u_pinMm;        // head (mm) needed to wet dry paper
uniform float u_dampS;        // saturation at which paper counts as damp (no pinning)
uniform float u_minMm;        // thinner than this is "dry"
uniform vec2 u_slope;         // the paper tilted: sin(angle), pointing DOWNHILL in layer space. 0 = flat.
                              // On the phone this comes from the gravity sensor; in the lab from the tilt pad.
uniform float u_cellMm;       // one cell (mm)
uniform float u_runMmPerS;    // how fast a full bead runs down an upright paper
uniform float u_runCapMmPerS; // the fastest running water may travel (mm/s); 0 = only the step's own limit (0.45 cells)
uniform float u_runMm;        // a bead this deep ABOVE the tooth runs freely; thinner water clings (speed ∝ depth²)
uniform float u_runHoldMm;    // water the tooth holds before any runs
uniform float u_runFilmMm;    // the film running water leaves behind on what it crosses
uniform float u_runPin;       // how much a bead's own weight helps it over a dry edge on a slope
uniform float u_runHoldK;     // a dry edge holds a running bead this much harder than still water
uniform float u_runCoherent;  // 1: whether a bead breaks an edge is decided by the whole bead, 0: cell by cell
uniform float u_steerScale;   // the paper relief that steers running water, in bead sizes
uniform float u_runSteer;     // how strongly the paper's valleys steer running water sideways
uniform float u_runAlong;     // how much of that the paper's bumps slow it along the slope (0..1)
uniform float u_beadCells;    // a running bead's size (cells)
uniform vec4 u_rect;          // the simulated rectangle: no water leaves it
uniform sampler2D u_bead;     // the bead field (jb_wet_bead.frag), valid while the paper is tilted
uniform float u_runCohere;    // how strongly a bead's own slope moves its water (drains a bead into its drips)

uniform float u_layerScale;   // layer px per doc px
uniform vec2 u_layerOrigin;   // layerPx = (docPx - origin) * scale: the fragment's doc px is derived, not interpolated
uniform float u_runSizing;    // how uneven the paper's sizing is at drip scale (0 = even)
uniform float u_dripGapMm;    // a bead lets go only where it stands highest within about this along its edge
uniform float u_quietMm;      // a neighbour pouring this much more (mm of bead) keeps this part of the edge shut
in vec2 v_docPx;

layout(location = 0) out vec4 o_flux;   // the slow levelling flow (kept from step to step: viscosity)
layout(location = 1) out vec4 o_run;    // running water this step (mm/s), signed along x and y

// JB_WET_COARSE (tasks/joybrush/specs/COARSE_WATER_20261021.md): the water lives on a grid of 2 x 2 pixel cells; this pass
// runs per cell, reads the water fields at that resolution (the atlas's half-resolution slots, shift 7, like the bead), and
// the ground under the water from u_terrain (per cell: paper relief x tooth + paint body, and absorbency, averaged from its
// four pixels each frame, jb_wet_terrain.frag). Without it, every read below is exactly what it was.
#ifdef JB_WET_COARSE
const highp int JB_W_SHIFT = 7;
const float JB_BEAD_SCALE = 1.0;   // the bead field's cells are the water's cells
uniform sampler2D u_terrain;
#else
const highp int JB_W_SHIFT = 8;
const float JB_BEAD_SCALE = 0.5;   // the bead field is at half the water's resolution
#endif
vec4 wf(sampler2D t, highp ivec2 q) { return jb_fetchS(t, q, JB_W_SHIFT); }
// The ground the water stands on at cell q: paper relief (mm) plus paint body (mm).
float groundAt(ivec2 q) {
#ifdef JB_WET_COARSE
    return wf(u_terrain, q).r;
#else
    return jb_fetch(u_waterBake, q).r * u_toothMm + jb_fetch(u_p0, q).a;
#endif
}
float absorbAt(ivec2 q) {
#ifdef JB_WET_COARSE
    return wf(u_terrain, q).g;
#else
    return jb_fetch(u_fluidBake, q).r;
#endif
}

float H(ivec2 q, out float w, out float s) {
    vec4 a = wf(u_w0, q);
    w = a.r; s = a.g;
    // The water's surface: paper, plus any paint body under it (water pools between impasto ridges and runs
    // round blobs), plus the water itself.
    return groundAt(q) + w;
}

float pinHold(ivec2 q, float s) {
    // Ragged fronts follow the paper: sizing is never uniform (the fluid map's absorbency), and the
    // water surface already includes the tooth, so a front stalls against bumps and runs along trenches.
    // On damp paper the hold mostly breaks, but not evenly: the front fingers along thirstier fibres,
    // which is what draws a bloom's cauliflower edge.
    float absorb = absorbAt(q);
    float dry = 1.0 - smoothstep(0.0, u_dampS, s);
    float dampHold = 0.35 * (1.0 - absorb) * (1.0 - absorb);
    return u_pinMm * (dry * (1.4 - 0.8 * absorb) + (1.0 - dry) * dampHold);
}

// Running water's bead (jb_wet_bead.frag): the water's depth Gaussian-blurred at half resolution, read
// bilinearly at a cell. Its slope (mm per mm) is taken across four cells.
// Read by hand (four texel taps, the jb_bilinear weights at the half-resolution cell), not by the sampler's LINEAR filter:
// the atlas addresses every tap, and both builds must do the same arithmetic.
float beadAt(vec2 cell) {
    return jb_bilinearLS(u_bead, (cell + 0.5) * JB_BEAD_SCALE, 7).r;
}
// The same, for the drip taps up to a drip gap and a millimetre away (beyond the NEAR build's reach: jb_bilinearLSFar).
float beadAtFar(vec2 cell) {
    return jb_bilinearLSFar(u_bead, (cell + 0.5) * JB_BEAD_SCALE, 7).r;
}
vec2 beadSlope(vec2 cell) {
    return vec2(beadAt(cell + vec2(2.0, 0.0)) - beadAt(cell - vec2(2.0, 0.0)),
                beadAt(cell + vec2(0.0, 2.0)) - beadAt(cell - vec2(0.0, 2.0))) / (4.0 * u_cellMm);
}
#ifndef JB_WET_COARSE
// beadAt(cell) and beadSlope(cell) together from 12 texel reads instead of 20 (MEDIA-SPEED, 2026-12-05). On full-resolution
// cells the bead field is at half resolution, so the slope's taps two cells away are exactly one bead texel away: the five
// bilinear reads share their blend weights and overlap in their texels (rows j, j+1 over columns i-1..i+2, and columns
// i, i+1 over rows j-1..j+2). Each read below is jb_bilinearLS's own arithmetic on the same texels, so the result is the
// same to the bit (joybrush/tools/media_wet_exact_parity_check.js, tilted scenarios, --base the commit before).
float beadTap(highp ivec2 q) {
#ifdef JB_ATLAS
    return jb_fetchS(u_bead, q, 7).r;
#else
    // jb_bilinear clamps each index to the texture on its own, so the shared reads clamp the same way.
    return texelFetch(u_bead, clamp(q, ivec2(0), textureSize(u_bead, 0) - 1), 0).r;
#endif
}
void beadHere(vec2 cell, out float wb, out vec2 gb) {
    vec2 p = (cell + 0.5) * JB_BEAD_SCALE - 0.5;
    highp ivec2 i = ivec2(floor(p));
    vec2 f = p - vec2(i);
    float a0 = beadTap(i + ivec2(-1, 0)), a1 = beadTap(i), a2 = beadTap(i + ivec2(1, 0)), a3 = beadTap(i + ivec2(2, 0));
    float b0 = beadTap(i + ivec2(-1, 1)), b1 = beadTap(i + ivec2(0, 1)), b2 = beadTap(i + ivec2(1, 1)), b3 = beadTap(i + ivec2(2, 1));
    float d0 = beadTap(i + ivec2(0, -1)), d1 = beadTap(i + ivec2(1, -1));
    float u0 = beadTap(i + ivec2(0, 2)), u1 = beadTap(i + ivec2(1, 2));
    wb = mix(mix(a1, a2, f.x), mix(b1, b2, f.x), f.y);
    float xp = mix(mix(a2, a3, f.x), mix(b2, b3, f.x), f.y), xm = mix(mix(a0, a1, f.x), mix(b0, b1, f.x), f.y);
    float yp = mix(mix(b1, b2, f.x), mix(u0, u1, f.x), f.y), ym = mix(mix(d0, d1, f.x), mix(a1, a2, f.x), f.y);
    gb = vec2(xp - xm, yp - ym) / (4.0 * u_cellMm);
}
#endif

// The paper's own slope at fibre scale (mm per mm): running water is steered into the valleys. Static, so it
// cannot feed back on the water.
vec2 paperSlope(ivec2 c, ivec2 size) {
    int d = max(2, int(u_steerScale * u_beadCells));
    ivec2 ql = jb_clampCell(c - ivec2(d, 0), size), qr = jb_clampCell(c + ivec2(d, 0), size);
    ivec2 qb = jb_clampCell(c - ivec2(0, d), size), qt = jb_clampCell(c + ivec2(0, d), size);
    // Paper relief and paint body both steer: a drip runs round a blob of paint.
    float l = groundAt(ql), r = groundAt(qr), b = groundAt(qb), t = groundAt(qt);
    return vec2(r - l, t - b) / (2.0 * float(d) * u_cellMm);
}

// Sizing is never even across a sheet: patches a few millimetres across hold a bead harder than others, so
// drips break away at irregular places instead of as evenly spaced icicles. In document space (the same on
// every layer and at every zoom).
float runSizingAt(vec2 docPx) {
    vec2 mm = docPx * u_cellMm * u_layerScale;
    float n = 0.65 * jb_vnoise2(mm / 2.4, 4099u) + 0.35 * jb_vnoise2(mm / 0.9, 4111u);
    return 1.0 + u_runSizing * (2.0 * n - 1.0);
}

bool outside(ivec2 q) {
    // The simulated rectangle's edge, and (atlas, B3) a tile taken out of the water: no flow either way.
    return float(q.x) < u_rect.x || float(q.y) < u_rect.y || float(q.x) >= u_rect.z || float(q.y) >= u_rect.w || jb_wall(q);
}

void main() {
    jb_atlasBegin();
    ivec2 c = jb_cell();
    ivec2 size = textureSize(u_w0, 0);
    vec2 docPx = u_layerOrigin + jb_fragPx() / u_layerScale;
    float w, s;
    float h0 = H(c, w, s);
    if (w <= 0.0) { o_flux = vec4(0.0); o_run = vec4(0.0); return; }
    vec4 prev = wf(u_flux, c);
    ivec2 nb[4] = ivec2[4](ivec2(-1, 0), ivec2(1, 0), ivec2(0, -1), ivec2(0, 1));
    float sl = length(u_slope);
    float tilted = smoothstep(0.0, 0.15, sl);
    vec2 sd = sl > 1.0e-5 ? u_slope / sl : vec2(0.0);
    // On a tilted paper: the bead here, how hard the paper holds it, and whether this part of the edge may let go.
    float wb = w, holdK = 1.0, breakable = 1.0, edge = 0.0;
    vec2 gb = vec2(0.0), nOut = vec2(0.0);
    if (sl > 1.0e-4) {
#ifdef JB_WET_COARSE
        wb = beadAt(vec2(c));
        gb = beadSlope(vec2(c));
#else
        beadHere(vec2(c), wb, gb);
#endif
        float sz = runSizingAt(docPx);
        holdK = u_runHoldK * sz;
        float gl = length(gb);
        if (gl > 1.0e-4) {
            nOut = -gb / gl;                      // where the bead falls away: out through its edge
            edge = smoothstep(0.08, 0.25, gl);
            // Fingers: a bead lets go only where it stands highest along its own edge, for how hard the paper
            // holds there. That point breaks into a drip, the drip drains the bead beside it, and the rest of
            // the edge holds. Without this a deep bead let go everywhere and slid down as one sheet with
            // ruler-straight sides (v9's first live try).
            // And while a neighbour is already pouring out (water a millimetre beyond its edge), this part holds
            // and the bead drains into that drip, as real water does; else each drained root made its neighbour
            // the new highest point and the edge unzipped into a wide curtain.
            // Only where the bead has an edge at all: away from one (edge = 0) the mix below is 1 whatever the taps say, and
            // they are most of this pass's reads (nine bead taps and four noise fields a cell; a wash is mostly not edge).
            if (edge > 0.0) {
                vec2 t = vec2(-nOut.y, nOut.x), out1 = nOut / u_cellMm;
                float L = 0.5 * u_dripGapMm / u_cellMm;
                float e0 = wb / sz, emax = 0.0, r0 = beadAtFar(vec2(c) + out1), rmax = 0.0;
                for (int k = -2; k <= 2; k++) {
                    if (k == 0) continue;
                    vec2 o = t * (L * float(k));
                    emax = max(emax, beadAtFar(vec2(c) + o) / runSizingAt(docPx + o / u_layerScale));
                    rmax = max(rmax, beadAtFar(vec2(c) + o + out1));
                }
                float peak = smoothstep(-0.02, 0.02, e0 - emax);
                float pouring = smoothstep(0.01, 0.03, r0);
                float quiet = 1.0 - smoothstep(u_quietMm, 3.0 * u_quietMm + 1.0e-4, rmax - r0);
                breakable = mix(1.0, max(peak, pouring) * quiet, edge);
            }
        }
    }
    vec4 f;
    for (int i = 0; i < 4; i++) {
        ivec2 q = jb_clampCell(c + nb[i], size);
        float wn, sn;
        float hn = H(q, wn, sn);
        // A tilt adds a gentle slope under the slow levelling too.
        float dh = h0 - hn + dot(u_slope, vec2(nb[i])) * u_cellMm;
        // Lubrication: a film's mobility grows with depth², so deep puddles level fast while the thin film
        // left on the tooth stays put instead of draining into the valleys.
        // The DONOR's depth decides: deep water feeds a thin edge (the outward flow that draws the dark
        // rim), while a thin film on the tooth stays put instead of draining into the valleys.
        float depth = w;
        float mobility = min(1.0, (depth / u_filmMm) * (depth / u_filmMm));
        float fi = max(0.0, prev[i] * u_keep + u_dt * u_flow * dh * mobility);
        if (wn < u_minMm) {
            // On a tilted paper the gathering bead is held by the same edge, judged as a whole bead (the slow
            // levelling must not seep it over cell by cell ahead of the running water's own test).
            float hold = pinHold(q, sn) * mix(1.0, holdK, tilted);
            float head = mix(dh, wb + dot(u_slope, vec2(nb[i])) * u_cellMm, tilted * u_runCoherent);
            // Only an edge facing downhill ever lets go on a slope; a stream's sides and its upper edge hold.
            float faces = smoothstep(0.25, 0.6, dot(sd, vec2(nb[i])));
            fi *= smoothstep(hold, hold * 1.6 + 1.0e-4, head) * mix(1.0, breakable * faces, tilted);
        }
        if (q == c || outside(c + nb[i])) fi = 0.0;
        f[i] = fi;
    }

    // Running water: on a tilted paper gravity carries water downhill as a kinematic wave (no momentum, so
    // no roll waves). Its speed grows with the bead's depth² (lubrication): deep water outruns the thin film
    // it leaves on the tooth, gathers into a bead at its front, and breaks through a dry edge only where the
    // bead is heavy and the paper lets go: drips. On a flat paper nothing here runs.
    vec2 run = vec2(0.0);
    if (sl > 1.0e-4) {
        // Water first fills the paper's tooth, which holds it; only the water standing above runs. So rough
        // paper holds a wash a smooth one lets go.
        float k = clamp((wb - u_runHoldMm) / u_runMm, 0.0, 1.0);
        // The paper steers running water sideways into its valleys (a drip wanders along the grain). Its bumps
        // only slow the water a little along the slope: a real valley is never deep enough to trap a running
        // bead on a tilted sheet, and letting it would sort the wash into spots.
        vec2 ps = paperSlope(c, size);
        float along = dot(ps, sd);
        // Only a deep, running bead is steered; a wash's thin sheet just slides (else it sorts into lace).
        float steer = u_runSteer * smoothstep(0.3 * u_runMm, u_runMm, wb - u_runHoldMm);
        // Surface tension levels a bead along itself: water runs from where the bead stands high to where it
        // has drained, so a drip that breaks away is fed from the bead beside it and the rest of the edge holds.
        vec2 drive = u_slope - steer * sl * (ps - (1.0 - u_runAlong) * along * sd) - u_runCohere * tilted * gb;
        // A held edge turns the water along itself: near a bead's edge (where the bead falls away), the part of
        // the flow pushing out through an edge that holds is taken away, and what is left slides along the
        // edge. So a slanted edge drains to its lowest point and drips THERE, instead of giving way all along
        // its length as a straight-sided curtain.
        if (edge > 0.0) {
            float down = max(0.0, dot(sd, nOut));
            float hold = holdK * pinHold(c, 0.0) / (1.0 + u_runPin * sl * down);
            float lets = smoothstep(hold, hold * 1.6 + 1.0e-4, wb + down * sl * u_cellMm) * breakable * smoothstep(0.25, 0.6, down);
            drive -= edge * (1.0 - lets) * max(0.0, dot(drive, nOut)) * nOut;
        }
        vec2 v = drive * (u_runMmPerS / u_cellMm) * k * k;          // cells per second
        float vm = length(v), vMax = 0.45 / u_dt;
        // On full-resolution cells that limit is 2.7 mm/s at the shipped step, and the look was tuned with it: fingers form
        // because the water cannot outrun them. Wider cells (the wet sheet) would let it run 2 to 8 times as fast and slide as
        // one sheet, so the host gives the limit in millimetres and it holds whatever the cell (WetSheet, 2026-11-10).
        if (u_runCapMmPerS > 0.0) vMax = min(vMax, u_runCapMmPerS / u_cellMm);
        if (vm > vMax) v *= vMax / vm;
        // Running water wets what it crosses: a thin film stays behind on the paper, so a drip leaves a wet
        // trail and a sliding wash never drains a spot bare.
        run = max(0.0, w - u_runFilmMm) * v;                        // mm/s, signed along x and y
        vec2 downDir = sd;
        for (int axis = 0; axis < 2; axis++) {
            float fa = run[axis];
            if (abs(fa) < 1.0e-9) continue;
            ivec2 step_ = axis == 0 ? ivec2(fa > 0.0 ? 1 : -1, 0) : ivec2(0, fa > 0.0 ? 1 : -1);
            ivec2 q = c + step_;
            if (!jb_inside(q, size)) continue;   // runs off the paper's edge (the window's; the atlas has none)
            if (outside(q)) { run[axis] = 0.0; continue; }
            float wn, sn;
            float hn = H(q, wn, sn);
            // A dry edge holds the bead back; on a slope the bead's weight helps it over (downhill only). The
            // hold fades as the cell ahead wets, not at the first trace (the slow levelling seeps a trace ahead,
            // and treating that as wet let a whole bead edge slide at once).
            float dryAhead = 1.0 - smoothstep(0.0, 2.0 * u_runFilmMm, wn);
            if (dryAhead > 0.0) {
                float down = max(0.0, dot(downDir, vec2(step_)));
                float hold = dryAhead * holdK * pinHold(q, sn) / (1.0 + u_runPin * sl * down);
                // The bead as a whole breaks the edge (its smoothed depth), so drips come away bead-wide rather
                // than one cell at a time.
                float head = mix(max(h0 - hn, wb), wb, u_runCoherent) + dot(u_slope, vec2(step_)) * u_cellMm;
                run[axis] *= smoothstep(hold, hold * 1.6 + 1.0e-4, head) * breakable * smoothstep(0.25, 0.6, down);
            }
        }
    }
#ifdef JB_WET_FIBRES
    // The bleed (owner, 2026-11-17: "paper fibres and pores all wicking and working and visible"). Thirsty paper beside a
    // wet edge draws the edge's water into itself through its fibres, and the pigment in that water with it: the feathered
    // edge of a stroke on unsized paper. No surface tension holds it back and no depth is needed to push it (the
    // levelling above has both): the pull is the paper's own, so the paper sets its pace (u_bleed: its absorbency less
    // its sizing, so a sized sheet keeps its crisp edge).
    //
    // Where it runs: along the fibres one can SEE. A fibre stands proud of the felt round it (baked once from the paper's
    // own relief, jb_media_bake.frag), and it is the fibres that carry: a cell on a fibre draws at the full pace, the
    // felt between fibres at u_bleedFelt of it. So the water runs out along each long fibre
    // that crosses the edge, at whatever angle it lies, and the felt only softens the edge between them. The fluid map
    // adds the sheet's larger pattern: its absorbency (strands of thirstier paper), and its grain: u_fibre x the map's
    // coherence more along the grain's axis and as much less across it; on a diagonal grain a pull along x and y
    // together is helped when the two go the grain's way and hindered when they cross it.
    // It leaves as running water does (o_run, signed along x and y): moved the same step, never kept to the next. On
    // each axis the side that draws harder takes it.
    if (u_bleed > 0.0) {
        vec4 fl = jb_fetch(u_fluidBake, c);
        // A paper with no fluid map bakes G = B = 0: no grain (a real map says "none" as 0.5, 0.5).
        vec2 grain = (fl.g == 0.0 && fl.b == 0.0) ? vec2(0.0) : fl.gb * 2.0 - 1.0;
        if (u_fibreForceOn > 0.5) grain = vec2(u_fibreForceC, u_fibreForceS);
        grain *= min(u_fibre, 0.9 / max(length(grain), 1.0e-4));
        vec2 take = vec2(0.0);
        for (int axis = 0; axis < 2; axis++) {
            for (int side = -1; side <= 1; side += 2) {
                ivec2 q = c + (axis == 0 ? ivec2(side, 0) : ivec2(0, side));
                if (!jb_inside(q, size) || outside(q)) continue;
                // Into paper that holds less than a film: u_bleedFilmMm of water drawn in this way (marked by a negative
                // wet age, jb_wet_update.frag), u_bleedThinMm of any other. Never into a wash standing deeper.
                vec4 an = wf(u_w0, q);
                float wn = an.r;
                float cap = an.b < 0.0 ? u_bleedFilmMm : u_bleedThinMm;
                if (wn >= w || wn >= cap) continue;
                float carry = mix(u_bleedFelt, 1.0, jb_fetch(u_waterBake, q).g);
                // Never more than a share of the difference in a step: the paper drawing cannot end up wetter than the edge.
                float share = min(u_bleedShare, u_bleed * u_dt * 2.0 * absorbAt(q) * carry * (axis == 0 ? 1.0 + grain.x : 1.0 - grain.x));
                float t = share * (w - wn) * (1.0 - smoothstep(0.5 * cap, cap, wn));
                if (t > abs(take[axis])) take[axis] = float(side) * t;
            }
        }
        if (take.x != 0.0 && take.y != 0.0) take *= 1.0 + sign(take.x * take.y) * grain.y;
        run += take / u_dt;
    }
#endif
    float out_ = (f.x + f.y + f.z + f.w + abs(run.x) + abs(run.y)) * u_dt;
    if (out_ > w) { f *= w / out_; run *= w / out_; }          // never move more water than the cell holds
    o_flux = f;
    o_run = vec4(run, 0.0, 0.0);
}
