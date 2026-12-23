// jb_paste_blade.glsl — a rigid blade's step (Palette knife 2 and 3, Scraper), both sides of the trade: the canvas pixel under
// it and the lane of its edge. One text for both ways of running it: a pass a side a step (jb_paste_dab.frag,
// jb_paste_brush.frag), and many steps in one go (jb_paste_blade.comp). GLSL functions only. Include after jb_paste.glsl; the
// includer first defines how the canvas is read, at layer px:
//   vec4 jb_bladeP0(vec2 lp), jb_bladeP1(vec2 lp)   the two paint planes, bilinear;   float jb_bladePaper(vec2 lp)   the paper's height

// The canvas pixel at [docPx] / [layerPx], holding p0, p1: false where the blade leaves it exactly as it is.
bool jb_bladeCanvas(vec2 docPx, vec2 layerPx, inout vec4 p0, inout vec4 p1) {
    vec2 rel = (docPx - u_center) / u_pxPerMm;
    // Rigid blade: paint above its underside comes off onto it; below it, the blade's paint fills up to it.
    float pxB = 1.0 / (u_pxPerMm * u_layerScale);
    float xb, yb;
    float cov = jb_bladeCover(rel, pxB, xb, yb);
    if (cov <= 0.0) return false;
    vec4 b0, b1;
    jb_bladeRead(xb, b0, b1);
    float load = b0.a;
    // Soft: wet paint under the blade goes along with it at half its speed (set paint stays). Its colour and its
    // thickness both, so a crossing trails what it crossed.
    if (u_bladeSoft > 0.0) {
        vec2 up = layerPx - u_travel * (u_bladeDrag * u_slideMm * u_pxPerMm * u_layerScale);
        vec4 q0 = jb_bladeP0(up), q1 = jb_bladeP1(up);
        float m = u_bladeSoft * cov * min(p1.a, q1.a);
        p0 = mix(p0, q0, m); p1.rgb = mix(p1.rgb, q1.rgb, m);
    }
    float t = p0.a;
    float open = p1.a;
    float valley = (1.0 - jb_bladePaper(layerPx)) * u_toothMm;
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
    if (any(isnan(p0)) || any(isnan(p1)) || isnan(open)) return false;   // keep the old values
    p0 = max(p0, vec4(0.0));
    p1 = vec4(max(p1.rgb, vec3(0.0)), clamp(open, 0.0, 1.0));
    return true;
}

// Lane [lane] of the edge, holding b0, b1 (its neighbours by jb_lane0 / jb_lane1): what it scrapes off and lets go in one step.
void jb_bladeLane(int lane, inout vec4 b0, inout vec4 b1) {
    vec4 was0 = b0, was1 = b1;
    // Paint creeps along the edge as it drags, so neighbouring lanes run dry together, not one by one.
    int before = max(lane - 1, 0), after = min(lane + 1, int(JB_LANES) - 1);
    float creep = 0.5 * (1.0 - exp(-u_slideMm));
    b0 = mix(b0, 0.5 * (jb_lane0(before) + jb_lane0(after)), creep);
    b1 = mix(b1, 0.5 * (jb_lane1(before) + jb_lane1(after)), creep);
    float xb = (float(lane) + 0.5) / JB_LANES * u_bladeLen;
    float half_ = jb_bladeHalf(xb);
    vec2 n = vec2(-u_bladeDir.y, u_bladeDir.x);
    vec2 docBase = u_center + xb * u_bladeDir * u_pxPerMm;
    float gain = 0.0, give = 0.0;
    vec3 gainK = vec3(0.0); float gainS = 0.0;
    for (int k = 0; k < 5; k++) {
        float yb = ((float(k) + 0.5) / 5.0 * 2.0 - 1.0) * half_;
        vec2 docPos = docBase + yb * n * u_pxPerMm;
        vec2 pos = (docPos - u_layerOrigin) * u_layerScale;
        vec4 p0 = jb_bladeP0(pos);
        vec4 p1 = jb_bladeP1(pos);
        float t = p0.a;
        float valley = (1.0 - jb_bladePaper(pos)) * u_toothMm;
        jb_lumpN = jb_bladeLumpAt(docPos / u_pxPerMm);
        float target = jb_bladeTarget(xb, yb, valley, b0.a);
        float r = 1.0 - exp(-u_rate * u_slideMm / max(2.0 * half_, 0.3));
        float rPick = jb_bladePick(half_);
        if (t > target) {
            float pick = (t - target) * rPick * max(p1.a, 0.15);
            gain += pick;
            gainK += (t > 1e-6 ? p0.rgb / t : vec3(0.0)) * pick;
            gainS += (t > 1e-6 ? p1.r / t : 0.0) * pick;
        } else {
            give += min(target - t, b0.a) * r * jb_bladeReach(t - valley, u_toothMm) * jb_bladeThin(b0.a) * u_bladeLay;
        }
    }
    // The cell trades the AVERAGE of its strip (the same per-pixel units the canvas pass uses).
    float strip = 0.2;
    give = min(give * strip, b0.a);
    float kb = b0.a > 1e-6 ? 1.0 - give / b0.a : 0.0;
    b0.rgb *= kb; b1.r *= kb; b0.a -= give;
    b0.rgb += gainK * strip; b1.r += gainS * strip; b0.a += gain * strip;
    if (any(isnan(b0)) || any(isnan(b1))) { b0 = was0; b1 = was1; return; }
    b0 = max(b0, vec4(0.0));
    b1 = max(b1, vec4(0.0));
}
