// NIGHT SKY: a real star field. Most stars are at the edge of seeing and a few are bright, each a point of light with
// its own warmth, paler and restless near the horizon where the air is thick. Every star listens to one note of the
// song and glints when it plays. The Milky Way comes from nightsky_map.frag. Light only: it hides nothing.
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;

#define DENSITY  uP[0].x
#define SIZEK    uP[0].y
#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define TWINKLE  uP[1].x
#define TWSPEED  uP[1].y
#define NOTES    uP[1].z
#define SHOOT    uP[2].y
#define HUESPIN  uP[2].z
#define COLOURK  uP[2].w
#define HORIZON  skyline(uP[3].x)
#define DRIFT    uP[3].z
#define GLOWK    uP[3].w
#define TUNED    uP[4].x
#define PLAY     uP[4].y

// One grid of stars, one to a cell at most. `faint` is the light of its dimmest star.
vec3 field(vec2 p, float cells, float seed, float share, float faint, float low) {
    vec2 q = p * cells + vec2(TIME * DRIFT * cells * 0.05, 0.0) + seed * 17.3;
    vec2 cell = floor(q);
    vec4 r = vec4(hash22(cell + seed), hash22(cell + seed + 31.7));
    share *= 0.30 + 1.10 * smoothstep(-0.6, 0.7, snoise(cell / cells * 2.3 + seed * 5.0));   // they gather and thin out
    if (r.x > share) return vec3(0.0);
    float u = r.x / share;
    vec2 at = fract(q) - 0.5 - (r.zw - 0.5) * 0.72;
    // For every bright star there are many faint ones: light goes as the share of stars brighter, to the minus 2/3.
    float flux = faint * pow(u + 0.004, -0.667);
    float d = length(at) / cells / max(uLookPx, 1e-5), px = uPx / max(uLookPx, 1e-5);
    float core = (0.52 + 0.16 * min(log2(1.0 + flux), 3.0)) * SIZEK, wide = sqrt(core * core + 0.20 * px * px);
    float light = exp(-d * d / (2.0 * wide * wide)) * core * core / (wide * wide);
    light += GLOWK * 0.030 * smoothstep(1.2, 5.0, flux) * exp(-d * 0.42) * smoothstep(0.5, 0.3, length(at));

    float ph = r.y * 61.0, air = TWINKLE * (0.30 + 0.70 * low);
    float glint = 1.0 + air * 0.55 * (sin(TIME * TWSPEED * (4.0 + 5.0 * r.z) + ph) * sin(TIME * TWSPEED * 2.3 + ph * 1.7));
    float note = spec(0.12 + 0.80 * r.y);
    glint *= mix(1.0, 0.50 + 2.1 * note * note, NOTES);

    vec3 warm = mix(vec3(0.66, 0.79, 1.0), vec3(1.0, 0.80, 0.58), smoothstep(0.35, 0.95, r.w));
    vec3 tint = mix(mix(vec3(0.92, 0.95, 1.0), warm, 0.65), palw(r.y + PALSHIFT + TIME * HUESPIN), COLOURK);
    if (TUNED > 0.0 && fract(r.y * 7.31 + r.w * 3.77) < TUNED) {
        // This one has a note of its own: as the note is struck it wakes, flickers, and sinks back with it.
        float f = 0.10 + 0.82 * fract(r.y * 13.7 + r.z * 5.3), now = spec(f), was = hist(f, 0.13);
        float struck = smoothstep(0.22, 0.80, now) * (0.30 + 0.70 * smoothstep(0.02, 0.25, now - was));
        float wake = PLAY * struck * (0.80 + 0.20 * sin(TIME * 23.0 + ph));
        glint = glint * (1.0 + 2.2 * wake);
        flux = min(flux, 2.4) + 0.24 * wake;
        // and for the brightest, the small cross of light an eye makes of it.
        vec2 c = abs(at) / cells / max(uLookPx, 1e-5);
        light += 0.10 * wake * min(flux, 2.0) * (exp(-c.x * 1.5 - c.y * 0.30) + exp(-c.y * 1.5 - c.x * 0.30)) * smoothstep(0.5, 0.25, length(at));
        tint = mix(tint, palw(0.10 + f * 0.5 + PALSHIFT), 0.35 * clamp(wake, 0.0, 1.0));
    }
    return tint * min(flux, 9.0) * light * max(glint, 0.0);
}

// A shooting star now and then: a bright head and a tail that fades along its path.
vec3 meteor(vec2 p) {
    float slot = floor(TIME / 3.7), tin = fract(TIME / 3.7) * 3.7;
    vec4 r = hash41(slot * 7.13 + uSeed);
    if (r.x > SHOOT || tin > 0.75) return vec3(0.0);
    vec2 from = vec2((r.y * 2.0 - 1.0) * EXT.x * 0.9, mix(HORIZON + 0.55, EXT.y, r.z));
    vec2 dir = normalize(vec2(r.w > 0.5 ? 1.0 : -1.0, -0.30 - r.w * 0.45));
    vec2 head = from + dir * tin * 1.5;
    float len = 0.16 + 0.26 * r.y, along = clamp(dot(p - head, -dir) / len, 0.0, 1.0);
    float d = length(p - head + dir * along * len) / uLookPx;
    float fade = smoothstep(0.75, 0.35, tin) * smoothstep(0.0, 0.10, tin);
    return vec3(0.85, 0.95, 1.0) * (exp(-d * d * 0.9) + 0.10 * exp(-d * 0.5)) * pow(1.0 - along, 2.0) * fade * 1.5;
}

void main() {
    vec2 p = vPos;
    vec4 far = texture(uMap0, viewUv(p));
    float up = p.y - HORIZON;
    float low = exp(-max(up, 0.0) * 2.6);
    vec3 col = vec3(0.0);
    col += field(p, 5.0, 1.0, 0.34 * DENSITY, 0.80, low);
    col += field(p, 17.0, 2.0, 0.42 * DENSITY, 0.15, low);
    col += field(p, 58.0, 3.0, DENSITY * (0.34 + 0.55 * far.a), 0.040, low);
    col *= 1.0 - 0.80 * low;
    if (SHOOT > 0.0) col += meteor(p);
    o = vec4((col + far.rgb) * smoothstep(-0.04, 0.02, up) * BRIGHTN, 0.0) * uOpacity;
}
