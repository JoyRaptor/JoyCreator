// GLOW GRID (sample Joy pack element, W1-P038): a soft neon grid that scrolls and breathes with the bass.
// A pack element's shader is only the body: the host puts the version, precision and common.glsl in front.
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define SPEEDF   uP[0].x
#define CELLS    uP[0].y
#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define PULSE    uP[1].x

void main() {
    vec2 p = vPos * CELLS;
    p.y += TIME * SPEEDF;
    vec2 g = abs(fract(p) - 0.5);
    float line = 0.5 - max(g.x, g.y);
    float w = max(uPx * CELLS, 1e-4);
    float glow = smoothstep(w * 1.5, 0.0, line) + 0.35 * exp(-line / (w * 6.0));
    float beat = 1.0 + BASS * PULSE;
    vec3 col = palw(floor(p.x) * 0.13 + floor(p.y) * 0.07 + PALSHIFT) * glow * beat * BRIGHTN;
    o = vec4(col, clamp(glow, 0.0, 1.0) * (1.0 - uAdd)) * uOpacity;
}
