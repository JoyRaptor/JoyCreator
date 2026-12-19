#version 300 es
// jb_wet_bead.frag — running water's bead field: the water's depth smoothed over a fraction of a millimetre,
// at half resolution. Pass 0 averages 2×2 cells of water; passes 1 and 2 blur that with a Gaussian along x,
// then along y. Only runs while the paper is tilted.
//
// A running bead moves as one body (surface tension holds it together), so the flux pass reads its speed,
// whether it breaks a dry edge, and its sideways slope from this field: water drains along a bead into a
// drip that has broken away, instead of the whole edge giving way. It must be a Gaussian, never a ring or a
// box of taps: their spectra have negative lobes, and a slope taken from them drives water UP some ripples,
// sorting a wash into stripes.
precision highp float;
precision highp int;
#include "media/jb_media_common.glsl"
#include "media/jb_media_atlas.glsl"

uniform sampler2D u_w0;     // pass 0: the water, full resolution (r = depth, mm)
uniform sampler2D u_src;    // passes 1, 2: the half-resolution field being blurred
uniform int u_pass;
uniform vec2 u_axis;        // (1, 0) or (0, 1)
uniform float u_sigma;      // in half-resolution cells (at most 4.8: the kernel stops at 12)

out vec4 o_bead;

void main() {
    jb_atlasBegin();
    ivec2 c = jb_cell();             // half-resolution cell
    if (u_pass == 0) {
#ifdef JB_WET_COARSE
        // Coarse water (COARSE_WATER_20261021): its cells are this field's cells.
        o_bead = vec4(jb_fetchS(u_w0, c, 7).r, 0.0, 0.0, 1.0);
#else
        ivec2 size = textureSize(u_w0, 0);
        float s = 0.0;
        for (int j = 0; j < 2; j++)
            for (int i = 0; i < 2; i++)
                s += jb_fetch(u_w0, jb_clampCell(c * 2 + ivec2(i, j), size)).r;
        o_bead = vec4(0.25 * s, 0.0, 0.0, 1.0);
#endif
        return;
    }
    ivec2 size = textureSize(u_src, 0);
    float r = min(12.0, ceil(2.5 * u_sigma));
    float sum = 0.0, wsum = 0.0;
#ifdef JB_BEAD_SLOPE
    // ATL-e step 1 (trial "quick running water"): the field's slope taken with the blur, as a derivative of the same
    // Gaussian (exact for the blurred field, per half-resolution cell): pass 1 (along x) keeps d/dx in g; pass 2 (along y)
    // blurs that in g and takes d/dy in b. The flux pass then reads the bead and its slope in one tap, not five.
    // d/dx of sum_j f(j) G(j - x) is sum_k f(x + k) (k / sigma^2) G(k).
    float dx = 0.0, dy = 0.0;
    for (int k = -12; k <= 12; k++) {
        float fk = float(k);
        if (abs(fk) > r) continue;
        float wk = exp(-fk * fk / (2.0 * u_sigma * u_sigma));
        vec4 v = jb_fetchS(u_src, jb_clampCell(c + k * ivec2(u_axis), size), 7);
        sum += wk * v.r;
        dx += wk * (u_pass == 1 ? v.r * fk / (u_sigma * u_sigma) : v.g);
        dy += wk * v.r * fk / (u_sigma * u_sigma);
        wsum += wk;
    }
    o_bead = vec4(sum / wsum, dx / wsum, u_pass == 2 ? dy / wsum : 0.0, 1.0);
#else
    for (int k = -12; k <= 12; k++) {
        float fk = float(k);
        if (abs(fk) > r) continue;
        float wk = exp(-fk * fk / (2.0 * u_sigma * u_sigma));
        sum += wk * jb_fetchS(u_src, jb_clampCell(c + k * ivec2(u_axis), size), 7).r;
        wsum += wk;
    }
    o_bead = vec4(sum / wsum, 0.0, 0.0, 1.0);
#endif
}
