// jb_paste_hair_cells.glsl — a hair brush's step (and the trowel's), the brush's side: what one cell of the brush (32 lanes x 8
// depths) holds after it. The same trade as jb_paste_hair.glsl from the other side, then the seep and the wick between
// neighbouring cells. One text for both ways of running it (jb_paste_brush.frag, jb_paste_hair.comp). GLSL functions only.
// Include after jb_paste.glsl and the reads jb_paste_hair.glsl names, plus vec4 jb_ground(vec2 lp): the layer's own pixels there.
uniform float u_wick;            // per step, toward the neighbours (0 = none)
uniform float u_active;          // 0: no contact this step (wicking only)
uniform float u_groundPick;      // 0..1: how readily bare ground dirties the hairs (0 = as before; the lab has no ground)

float surfaceAt(vec2 lp) { return jb_bladePaper(lp) * u_toothMm + jb_bladeP0(lp).a; }

// Cell [cell], holding b0, b1.
void jb_hairCell(ivec2 cell, inout vec4 b0, inout vec4 b1) {
    float a = ((float(cell.x) + 0.5) / JB_LANES) * 2.0 - 1.0;
    float delta = (float(cell.y) + 0.5) / JB_DEPTH;
    float b = u_len - delta * u_lenMax;
    jb_cap = u_cellCap * jb_pasteProf(delta);   // how full this cell holds (it trades from its own depth)
    u_hairLen = jb_pNoise1((a + 1.0) * 8.0, uint(u_seed) + 41u);
    jb_press = jb_pasteForce(a);
    if (u_ends > 0.5) jb_tip = jb_pasteTip(a);
    float cover = u_active > 0.5 && u_shape < 2.5 ? jb_pasteCover(a, b, 0.02, 0.05) : 0.0;
    if (cover > 0.0) {
        vec2 docPos = u_center + (a * jb_pasteHalfW() * u_wDir + b * u_lDir) * u_pxPerMm;
        vec2 pos = (docPos - u_layerOrigin) * u_layerScale;          // layer px
        // The cell is a strip of hair: read the paint across its width.
        vec2 side = u_wDir * (jb_pasteHalfW() / JB_LANES) * u_pxPerMm * u_layerScale;
        vec4 p0 = (jb_bladeP0(pos - side) + jb_bladeP0(pos) + jb_bladeP0(pos + side)) / 3.0;
        vec4 p1 = (jb_bladeP1(pos - side) + jb_bladeP1(pos) + jb_bladeP1(pos + side)) / 3.0;
        float load = b0.a;
        float hair = jb_pasteHair(a, docPos);
        float here = surfaceAt(pos);
        float o = 8.0 * u_layerScale;
        float sR = surfaceAt(pos + vec2(o, 0)), sL = surfaceAt(pos - vec2(o, 0));
        float sU = surfaceAt(pos + vec2(0, o)), sD = surfaceAt(pos - vec2(0, o));
        float around = 0.25 * (sR + sL + sU + sD);
        float give = jb_pasteGive(clamp(load / max(jb_cap, 1e-6), 0.0, 1.0));
        float rise = 0.375 * ((sL - sR) * u_lDir.x + (sD - sU) * u_lDir.y);   // as the canvas pass
        float c = cover * smoothstep(-0.02, 0.02, here - around + give - jb_pasteGraze(hair)) * jb_pasteDry(jb_tip, here - around, rise, u_toothMm);

        float t = p0.a;
        vec3 Kc = t > 1e-6 ? p0.rgb / t : vec3(0.0);
        vec3 Sc = t > 1e-6 ? p1.rgb / t : vec3(0.0);
        float open = p1.a;
        float valley = (1.0 - jb_bladePaper(pos)) * u_toothMm;
        float target = jb_pasteRide(jb_pasteTarget(a, load, hair, b, valley, docPos), t, open, clamp(load / max(jb_cap, 1e-6), 0.0, 1.0));
        float r = 1.0 - exp(-u_rate * u_slideMm / max(u_len, 0.2));
        if (target > t) {
            float dep = min((jb_pasteFast(target, t, valley) * jb_pasteRateFast() + (target - t - jb_pasteFast(target, t, valley)) * r) * c, load);
            vec3 kv = load > 1e-6 ? b0.rgb / load : vec3(0.0);
            float sv = load > 1e-6 ? b1.r / load : 0.0;
            b0.rgb -= kv * dep; b1.r -= sv * dep; b0.a -= dep;
        } else {
            float pick = (t - target) * r * c * open * jb_pastePlough();
            b0.rgb += Kc * pick; b1.r += dot(Sc, vec3(1.0 / 3.0)) * pick; b0.a += pick;
        }
        // Swap, the brush's side: what went down is replaced in the cell by what came up.
        float sw = jb_pasteSwapRate(hair) * r * c * open * smoothstep(0.0, 0.2 * jb_cap, b0.a);
        if (b0.a > 1e-6 && t > 1e-6 && sw > 0.0) {
            // Per unit of canvas area the cell trades a layer t thick; relative to the cell's own amount.
            float ex = min(1.0, sw * t / max(b0.a, 1e-6));
            vec3 kv = mix(b0.rgb / b0.a, Kc, ex);
            float sv = mix(b1.r / b0.a, dot(Sc, vec3(1.0 / 3.0)), ex);
            b0.rgb = kv * b0.a; b1.r = sv * b0.a;
        }
        // Stirring dirties the brush with the wet paint it moves through.
        float m = u_mix * r * c * open * 0.5;
        if (b0.a > 1e-6 && t > 1e-6 && m > 0.0) {
            vec3 kv = mix(b0.rgb / b0.a, Kc, m);
            float sv = mix(b1.r / b0.a, dot(Sc, vec3(1.0 / 3.0)), m);
            b0.rgb = kv * b0.a; b1.r = sv * b0.a;
        }
        // P034, thick paint picks up colour underneath: where no paint lies yet, the layer's own pixels (ink, stamp paint, old
        // paint that has set) dirty the hairs dragged over them, so their colour is carried on into what the brush lays next.
        // The pixels themselves stay. Colour to paint as opaquePaint (Paste.kt): S = 30 per mm, K from the linear colour.
        if (u_groundPick > 0.0 && b0.a > 1e-6) {
            vec4 g = jb_ground(pos);
            float gp = min(1.0, u_groundPick * u_mix * r * c * g.a * (1.0 - smoothstep(0.0, 0.05, t)));
            if (gp > 0.0 && g.a > 0.02) {
                vec3 lin = clamp(jb_srgbToLinear(clamp(g.rgb / g.a, 0.0, 1.0)), 0.06, 0.95);
                vec3 Kg = 30.0 * (1.0 - lin) * (1.0 - lin) / (2.0 * lin);
                b0.rgb = mix(b0.rgb / b0.a, Kg, gp) * b0.a;
                b1.r = mix(b1.r / b0.a, 30.0, gp) * b0.a;
            }
        }
    }
    // Seep (u_carry): paint moves along the hair between this cell and its neighbours nearer the ferrule and nearer the
    // tip, each pair by how full the two are (jb_pasteSeep, the same number from both cells' old state). Its colour is the
    // giving cell's one mixed paint.
    if (u_carry > 0.0) {
        int j = cell.y;
        vec4 own = jb_cells0(cell);
        vec4 own1 = jb_cells1(cell);
        float capOwn = u_cellCap * jb_pasteProf((float(j) + 0.5) / JB_DEPTH);
        if (j < int(JB_DEPTH) - 1) {
            vec4 up = jb_cells0(cell + ivec2(0, 1));
            vec4 up1 = jb_cells1(cell + ivec2(0, 1));
            float f = jb_pasteSeep(up.a, u_cellCap * jb_pasteProf((float(j) + 1.5) / JB_DEPTH), own.a, capOwn);
            if (f > 0.0) { b0 += up * (f / up.a); b1 += up1 * (f / up.a); }
            else if (f < 0.0) { b0 += own * (f / own.a); b1 += own1 * (f / own.a); }
        }
        if (j > 0) {
            vec4 dn = jb_cells0(cell - ivec2(0, 1));
            vec4 dn1 = jb_cells1(cell - ivec2(0, 1));
            float g = jb_pasteSeep(own.a, capOwn, dn.a, u_cellCap * jb_pasteProf((float(j) - 0.5) / JB_DEPTH));
            if (g > 0.0) { b0 -= own * (g / own.a); b1 -= own1 * (g / own.a); }
            else if (g < 0.0) { b0 -= dn * (g / dn.a); b1 -= dn1 * (g / dn.a); }
        }
    }
    // Wick: paint creeps between neighbouring cells, mostly along the hair (tip ↔ belly).
    if (u_wick > 0.0) {
        ivec2 sz = ivec2(int(JB_LANES), int(JB_DEPTH));
        vec4 up = jb_cells0(clamp(cell + ivec2(0, 1), ivec2(0), sz - 1));
        vec4 dn = jb_cells0(clamp(cell - ivec2(0, 1), ivec2(0), sz - 1));
        vec4 lf = jb_cells0(clamp(cell - ivec2(1, 0), ivec2(0), sz - 1));
        vec4 rt = jb_cells0(clamp(cell + ivec2(1, 0), ivec2(0), sz - 1));
        vec4 own = jb_cells0(cell);
        // With carry the seep above is the flow along the hair (by fullness); the wick keeps only its sideways creep.
        b0 += u_wick * ((1.0 - u_carry) * (up + dn - 2.0 * own) + 0.25 * (lf + rt - 2.0 * own));
        vec4 up1 = jb_cells1(clamp(cell + ivec2(0, 1), ivec2(0), sz - 1));
        vec4 dn1 = jb_cells1(clamp(cell - ivec2(0, 1), ivec2(0), sz - 1));
        vec4 lf1 = jb_cells1(clamp(cell - ivec2(1, 0), ivec2(0), sz - 1));
        vec4 rt1 = jb_cells1(clamp(cell + ivec2(1, 0), ivec2(0), sz - 1));
        vec4 own1 = jb_cells1(cell);
        b1 += u_wick * ((1.0 - u_carry) * (up1 + dn1 - 2.0 * own1) + 0.25 * (lf1 + rt1 - 2.0 * own1));
    }
    if (any(isnan(b0)) || any(isnan(b1))) { b0 = jb_cells0(cell); b1 = jb_cells1(cell); }
    b0 = max(b0, vec4(0.0));
    b1 = max(b1, vec4(0.0));
}
