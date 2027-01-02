// NORTHERN LIGHTS: every point of the map (borealis_map.frag) raised up its field line. A pixel looks up through the
// light standing over each place between it and the horizon: a sharp hem at the bottom, then a long fade upwards,
// green below, the palette's far end in the thin air at the top. Hits climb the rays as they fade.
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;

#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define HORIZON  uP[1].x
#define TALL     uP[2].x
#define VEIL     uP[2].w
#define HEM      uP[3].x
#define CROWN    uP[3].y
#define OVERHEAD uP[3].z
#define SURGE    uP[4].y
#define CLIMB    uP[5].x
#define LEAN     uP[5].y
#define HUESPIN  uP[5].z

const int STEPS = 26;

void main() {
    vec2 p = vPos;
    float e = p.y - HORIZON;
    float shift = PALSHIFT + TIME * HUESPIN;
    float up = max(e, 0.0);
    float pulse = 1.0 + SURGE * (0.75 * LEVEL + 0.35 * ENERGY - 0.35);

    // The glow of all of it in the air, lowest and widest near the horizon.
    float glow = VEIL * (0.010 * exp(-up * 0.9) + 0.022 * exp(-up * 3.2)) * exp(min(e, 0.0) * 5.0);
    vec3 col = mix(palw(0.10 + shift), vec3(0.25, 0.5, 0.6), 0.35) * glow * (0.7 + 0.5 * ENERGY);
    // Two lights, as in the real sky: the low one fades first, and the high one is only seen above it.
    vec3 low = palw(0.02 + shift), mid = palw(0.17 + shift), high = palw(0.40 + shift), hem = palw(0.48 + shift);

    if (e > 0.004) {
        float reach = 1.9 * TALL;
        float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        vec3 sum = vec3(0.0);
        for (int i = 0; i < STEPS; i++) {
            float u = (float(i) + 0.5 + (jit - 0.5) * 0.3) / float(STEPS);
            float k = u * u * reach, dk = 2.0 * u * reach / float(STEPS);
            float h = 1.0 + k;
            // This point of the light stands `away`; its field line comes down to the map at `foot`. Lean: the lines
            // tip away from us, so they close in overhead.
            float away = h * OVERHEAD / e, foot = away - LEAN * k;
            if (foot < 0.05) break;
            float rows = e / (h * h) * dk * 128.0 / viewBox().w;      // rows of the map between two looks
            vec4 m = textureLod(uMap0, viewUv(vec2(p.x * away / foot, HORIZON + OVERHEAD / foot)),
                                clamp(log2(max(rows, 1e-3)) + 0.8, 0.0, 4.0));
            float a = k / (0.50 * TALL * max(m.g, 0.2));               // 0 at the hem, about 1 where it has faded
            float rise = smoothstep(0.0, 0.035, k);
            float end = 1.0 - smoothstep(0.7, 1.0, u);
            float heard = 1.0 + CLIMB * (hist(m.b, a * 0.22) - 0.25) * 1.2;
            vec3 c = low * exp(-a * 2.1) + mid * 0.55 * a * exp(-a * 1.9);
            c += high * CROWN * 0.62 * smoothstep(0.1, 0.9, a) * exp(-a * 0.95);
            c = mix(c, hem, HEM * m.a * (1.0 - smoothstep(0.0, 0.075, k)) * 0.6);
            sum += c * (m.r * rise * end * max(heard, 0.15) * dk);
        }
        col += sum * pulse;
    }
    o = vec4(col * BRIGHTN, 0.0) * uOpacity;
}
