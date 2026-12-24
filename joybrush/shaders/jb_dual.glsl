// One immutable periodic secondary mask per stroke. All operations only remove primary coverage.
uniform int u_dualMode; // 0 legacy, 1 multiply, 2 arithmetic subtract, 3 minimum
uniform highp sampler2D u_dualMask;
uniform float u_dualInvPeriod;
// A mask that lies still under the stroke (DualTipSpec.alongStroke): 1 / the brush's own radius, and what one dab takes of it
// (DualTips.share). Unset reads 0: the mask rides on the dab, as before.
uniform vec2 u_dualStill;
flat in vec2 v_dualAt; // the dab's centre from the stroke's beginning, document px

float jb_dualStill(vec2 dabOffsetPx) {
    vec2 p = (v_dualAt + dabOffsetPx) * u_dualStill.x;
    const float c = 0.92106099, s = 0.38941834; // DualTips.TURN_COS, TURN_SIN
    float m = textureLod(u_dualMask, vec2(c*p.x - s*p.y, s*p.x + c*p.y)*u_dualInvPeriod + vec2(0.5), 0.0).r;
    return u_dualMode == 2 ? pow(m, u_dualStill.y) : 1.0 - pow(1.0 - m, u_dualStill.y);
}

float jb_dualCombine(float primary, float secondary) {
    if (u_dualMode == 1) return primary*secondary;
    if (u_dualMode == 2) return max(primary-secondary, 0.0);
    return min(primary, secondary);
}

float jb_dualTipCoverage(float primary, vec2 offsetPx, vec2 dabOffsetPx, JbTip t) {
    if (u_dualMode == 0) return primary;
    if (u_dualStill.x > 0.0) return jb_dualCombine(primary, jb_dualStill(dabOffsetPx));
    float c = cos(t.angle), s = sin(t.angle);
    vec2 q = vec2(c*offsetPx.x+s*offsetPx.y, -s*offsetPx.x+c*offsetPx.y);
    float a = clamp(t.aspect, -1.0, 1.0);
    vec2 raw = t.radiusPx * vec2(a > 0.0 ? 1.0-a : 1.0, a < 0.0 ? 1.0+a : 1.0);
    vec2 axes = max(raw, vec2(max(t.minPx, 0.5)*0.5));
    float along = clamp(q.y/axes.y*0.5+0.5, 0.0, 1.0);
    float widthScale = max(1.0-clamp(t.taper, 0.0, 1.0)*along, 1e-3);
    vec2 normalized = q/(axes*vec2(widthScale, 1.0));
    float secondary = textureLod(u_dualMask, normalized*u_dualInvPeriod+vec2(0.5), 0.0).r;
    return jb_dualCombine(primary, secondary);
}
