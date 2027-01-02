// SPRUCE TREES: the forest at the roadside, sliding past the window in front of everything, the nearest fastest and a
// little blurred by it. Each tree takes its height from how loud the song was as it came into view, so a stand of them
// is the last bars you heard; quiet stretches leave open snow. Paint: it hides what is behind it.
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define DENSITY  uP[0].x
#define TALL     uP[0].y
#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define HORIZON  skyline(uP[1].x)
#define SPEEDK   uP[1].y
#define ROWS     uP[1].z
#define NEAREST  uP[1].w
#define SNOW     uP[2].x
#define SOUND    uP[2].y
#define EYE      uP[2].z
#define AURORA   uP[2].w
#define MOON     uP[3].x
#define MOONSIDE uP[3].y
#define BLUR     uP[3].z
#define HUESPIN  uP[3].w
#define FULL     uP[4].x
#define PULSE    uP[4].y

void main() {
    vec2 p = vPos;
    vec3 col = vec3(0.0);
    float cover = 0.0, speed = abs(SPEEDK);
    vec3 green = mix(palw(0.06 + PALSHIFT + TIME * HUESPIN), vec3(0.52, 0.66, 0.80), 0.55);
    float beat = 1.0 + PULSE * (0.3 * LEVEL + 0.9 * ENERGY - 0.40);
    int n = int(clamp(ROWS + 0.5, 1.0, 5.0));
    for (int i = 0; i < 5; i++) {                      // the nearest row first; each only shows past the ones before
        if (i >= n || cover > 0.99) break;
        float fi = float(i), z = NEAREST * pow(1.42, fi);
        float foot = HORIZON - EYE / z;
        float up = (p.y - foot) * z;
        if (up < -0.30 || up > 3.6 * TALL) continue;
        float gap = 0.62 + 0.10 * fi;
        float x = p.x * z + TIME * SPEEDK + fi * 41.3 + uSeed * 31.7;
        float cell = floor(x / gap);
        vec4 r = hash41(cell * 1.37 + fi * 91.0 + uSeed);
        float trunk = (cell + 0.5 + (r.x - 0.5) * 0.45) * gap;

        // What the song was doing when this tree came into view.
        float side = SPEEDK < 0.0 ? -1.0 : 1.0;
        float age = (EXT.x * z + 0.4 - side * (trunk - (x - p.x * z))) / max(speed, 0.05);
        float loud = smoothstep(0.10, 0.75, land(age, 0.6).w);
        float made = SOUND * smoothstep(0.0, 0.05, speed);
        float stand = smoothstep(-0.35, 0.55, snoise(vec2(cell * 0.17, fi * 7.0 + uSeed)));   // stands and clearings
        if (r.y > DENSITY * (0.12 + 1.75 * stand) * mix(1.0, 0.45 + 0.9 * loud, made)) continue;
        float high = TALL * (0.40 + 1.25 * r.z * r.z + 0.35 * r.w) * mix(1.0, 0.55 + 0.85 * loud, made) * (0.8 + 0.10 * fi);

        up += 0.26 * (hash11(cell + fi * 53.0) - 0.35);   // the ground they stand on rises and falls
        float h = up / high;                           // 0 at the snow, 1 at the tip
        if (h > 1.0 || h < -0.1) continue;
        float dx = x - trunk - 0.02 * sin(h * 5.0 + r.x * 9.0), a = abs(dx);
        float lr = dx < 0.0 ? 0.0 : 1.0;
        // Boughs: tiers that hang outwards, shorter to the tip, no two alike.
        float room = gap * (0.5 - 0.45 * abs(r.x - 0.5));   // never past the edge of its own ground
        float half_ = min(high * 0.155 * FULL * (0.85 + 0.3 * r.w), room * 0.78);
        float tier = h * (9.0 + 7.0 * r.z) + a / max(half_, 1e-3) * 0.55 + 0.37 * lr;
        float k = fract(tier), id = floor(tier) + lr * 31.0 + cell * 7.0;
        float out_ = half_ * pow(clamp(1.0 - h, 0.0, 1.0), 0.85) * (0.50 + 0.50 * (1.0 - k)) * (0.72 + 0.50 * hash11(id));
        out_ += half_ * 0.10 * snoise(vec2(h * 46.0 * high, lr * 9.0 + cell));
        out_ = max(out_, 0.016 * high * (1.0 - h));    // the trunk
        float soft = (uPx + BLUR * speed * 0.010 / z) * z;
        float in_ = clamp((out_ - a) / soft + 0.5, 0.0, 1.0) * smoothstep(-0.015, 0.025, up - 0.025 * snoise(vec2(x * 1.9, fi)));   // the drift they stand in
        if (in_ <= 0.0) continue;

        // Snow lies on the top of each bough; the moon catches one side; the sky glows on all of it a little.
        float lie = SNOW * smoothstep(0.42, 0.95, k) * smoothstep(0.03, 0.25, h) * (0.45 + 0.55 * hash11(id + 3.0));
        float lit = clamp(0.5 + 0.5 * sign(MOONSIDE) * dx / max(out_, 1e-3), 0.0, 1.0) * abs(MOONSIDE);
        vec3 skin = mix(vec3(0.012, 0.018, 0.020), vec3(0.62, 0.70, 0.80), lie * 0.85);
        vec3 light = green * AURORA * 0.065 * (0.35 + 0.65 * h) * beat + vec3(0.55, 0.70, 1.0) * MOON * 0.085 * lit
                   + vec3(0.36, 0.45, 0.64) * 0.040;
        col += skin * light * in_ * (1.0 - cover);
        cover += in_ * (1.0 - cover);
    }
    o = vec4(col * BRIGHTN, cover * (1.0 - uAdd)) * uOpacity;
}
