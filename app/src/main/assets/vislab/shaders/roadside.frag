// ROADSIDE: what stands by the road, each thing one sound of the song (SongMap says which). Kicks are big spruces,
// snares young ones under snow, plucked notes frosted birches as tall as the note is high, hi-hats dry grass on the
// verge, and a sound unlike the rest is a landmark: an old lone birch, a cabin with its light on, a road sign. In a
// recorded song each passes the middle of the view on its own beat and catches the light as it does; live, it comes in
// at the edge as it sounds. No sound, no trees. Paint: it hides what is behind it.
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define MANY     uP[0].x
#define TALL     uP[0].y
#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define HORIZON  skyline(uP[1].x)
#define SPEEDK   songSpeed(uP[1].y)
#define GRASS    uP[1].z
#define NEAREST  uP[1].w
#define SNOW     uP[2].x
#define BIRCH    uP[2].y
#define EYE      uP[2].z
#define AURORA   uP[2].w
#define MOON     uP[3].x
#define MOONSIDE uP[3].y
#define BLUR     uP[3].z
#define HUESPIN  uP[3].w
#define FULL     uP[4].x
#define CATCH    uP[4].y
#define SHED     uP[4].z
#define MARKS    uP[4].w

// The lanes from the nearest to the furthest, and how deep each is against the nearest.
const int LANE[7] = int[7](1, 0, 2, 3, 6, 4, 5);
const float DEEP[7] = float[7](1.0, 1.14, 1.42, 2.02, 2.45, 2.86, 4.07);

// A bare birch with frost on it: a pale trunk, boughs that reach up and out, and a haze of twigs. x = solid, y = frost.
vec2 birch(float dx, float h, float high, float seed, float soft) {
    dx += high * (0.010 * sin(h * 9.0 + seed * 40.0) + 0.05 * (seed - 0.5) * h * h);
    float q = dx / high, a = abs(q), side = dx < 0.0 ? 0.0 : 1.0;
    float crown = 0.19 * FULL * smoothstep(0.20, 0.52, h) * pow(max(1.0 - h, 0.0), 0.50) * (0.80 + 0.4 * hash11(seed * 91.0 + side));
    float trunk = clamp((high * 0.011 * (1.1 - h) - a * high) / soft + 0.5, 0.0, 1.0);
    // Limbs leave the trunk steeply and bow outwards; no two start level, and each ends where it likes.
    float bent = h - 1.55 * pow(a + 1e-4, 0.80) + 0.020 * snoise(vec2(q * 21.0, h * 9.0 + seed * 60.0));
    float v = bent * 9.0 + side * 0.47 + seed * 7.0, id = floor(v) + side * 17.0 + seed * 90.0;
    float k = abs(fract(v) - 0.5) / 9.0 * high, out_ = crown * (0.45 + 0.75 * hash11(id));
    float limb = clamp((0.0042 * high * (1.0 - 0.75 * a / max(out_, 1e-3)) - k * 0.62) / soft + 0.42, 0.0, 1.0) * step(a, out_) * step(0.14, bent);
    // and the twigs are too fine to count: frost caught in a haze of them, drawn along the limbs.
    float fine = snoise(vec2(q * 60.0 + seed * 31.0, bent * 34.0)) * 0.6 + 0.4 * snoise(vec2(q * 120.0, bent * 90.0 + seed * 7.0));
    float haze = smoothstep(crown * 1.15, crown * 0.15, a) * smoothstep(0.24, 0.50, h) * smoothstep(-0.5, 0.9, fine);
    return vec2(max(trunk, limb), haze * 0.60);
}

void main() {
    vec2 p = vPos;
    vec3 col = vec3(0.0);
    float cover = 0.0, speed = max(abs(SPEEDK), 0.05), way = SPEEDK < 0.0 ? -1.0 : 1.0;
    vec3 green = mix(palw(0.06 + PALSHIFT + TIME * HUESPIN), vec3(0.52, 0.66, 0.80), 0.55);
    vec3 night = vec3(0.36, 0.45, 0.64) * 0.040, moonlight = vec3(0.55, 0.70, 1.0) * MOON * 0.085;
    for (int i = 0; i < 7; i++) {
        if (cover > 0.99) break;
        float z = NEAREST * DEEP[i], up0 = (p.y - HORIZON + EYE / z) * z;
        int lane = LANE[i];
        if (up0 < -0.35 || up0 > (lane == 0 ? 0.6 : 3.2 * TALL)) continue;
        float at = songAt(p.x, z, SPEEDK);
        vec4 pair[2];
        scoreLane(lane, at, pair[0], pair[1]);
        for (int j = 0; j < 2; j++) {
            vec4 e = pair[j];
            float kind = floor(e.y), s = e.y - kind, seed = e.w;
            float dx = e.x * speed * way;
            if (kind < 0.5 || abs(dx) > 1.1 * TALL + 0.3) continue;
            float own = hash11(seed * 531.0 + s * 97.0);                       // the same few trees, no two quite alike
            if (kind < 3.5 && s < 0.95 * (1.0 - MANY)) continue;                 // fewer = only the stronger sounds get one
            float age = e.x - at;                                             // seconds since it sounded
            float rung = age > 0.0 ? smoothstep(0.0, 0.05, age) * exp(-age * 2.2) : 0.0;
            float soft = (uPx + BLUR * speed * 0.006 / z) * z;
            float up = up0 + 0.22 * (seed - 0.4) * (lane == 0 ? 0.3 : 1.0);    // the ground they stand on rises and falls
            float ground = smoothstep(-0.015, 0.025, up - 0.025 * snoise(vec2(dx * 1.9 + seed * 9.0, float(i))));
            float in_ = 0.0, frost = 0.0, lie = 0.0, lit = 0.5, h = 0.0;
            vec3 skin = vec3(0.012, 0.018, 0.020), own_ = vec3(0.0);

            if (kind < 2.5) {
                // Spruce: tiers that hang outwards, shorter to the tip, no two alike.
                bool big = kind < 1.5;
                float high = TALL * (big ? 0.42 + 1.15 * s * s + 0.50 * (seed - 0.3) : 0.34 + 0.38 * s + 0.24 * seed);
                h = up / high;
                if (h > 1.0 || h < -0.1) continue;
                dx -= 0.02 * sin(h * 5.0 + seed * 9.0);
                float a = abs(dx), lr = dx < 0.0 ? 0.0 : 1.0;
                float half_ = high * (big ? 0.155 : 0.21) * FULL * (0.85 + 0.3 * own);
                float tier = h * (big ? 9.0 + 7.0 * seed : 7.0) + a / half_ * 0.55 + 0.37 * lr;
                float k = fract(tier), id = floor(tier) + lr * 31.0 + seed * 700.0;
                float out_ = half_ * pow(clamp(1.0 - h, 0.0, 1.0), 0.85) * (0.50 + 0.50 * (1.0 - k)) * (0.72 + 0.50 * hash11(id));
                out_ += half_ * 0.10 * snoise(vec2(h * 46.0 * high, lr * 9.0 + seed * 77.0));
                out_ = max(out_, 0.016 * high * (1.0 - h));
                in_ = clamp((out_ - a) / soft + 0.5, 0.0, 1.0);
                lie = SNOW * (big ? 1.1 : 1.6) * smoothstep(0.42, 0.95, k) * smoothstep(0.03, 0.25, h) * (0.45 + 0.55 * hash11(id + 3.0));
                float top = smoothstep(0.30, 0.95, k) * smoothstep(0.0, 0.2, h) * (0.35 + 0.65 * smoothstep(-0.6, 0.5, snoise(vec2(dx * 22.0, up * 15.0) + seed * 33.0)));
                // It lies in clumps out on the boughs, and the heart of the tree stays dark.
                lie *= smoothstep(0.02, 0.32, a / max(out_, 1e-3)) * (0.50 + 0.50 * smoothstep(-0.5, 0.4, snoise(vec2(dx * 34.0, up * 26.0) + seed * 60.0)));
                lit = 0.5 + 0.5 * sign(MOONSIDE) * dx / max(out_, 1e-3);
                // As it sounds, the light runs over every bough, snow or not.
                own_ = (green * 0.9 + vec3(0.10, 0.13, 0.17)) * CATCH * rung * (0.25 + 0.75 * s) * in_ * (0.020 + 0.17 * top * (0.3 + 0.7 * a / max(out_, 1e-3)));
            } else if (kind < 3.5) {
                float high = TALL * (0.60 + 1.15 * e.z + 0.25 * seed);
                h = up / high;
                if (BIRCH <= 0.0 || own > BIRCH || h > 1.0 || h < -0.1) continue;
                vec2 b = birch(dx, h, high, seed, soft);
                in_ = b.x; frost = b.y;
                skin = mix(vec3(0.62, 0.65, 0.68), vec3(0.05), step(0.72, hash11(floor(up * 60.0) + seed * 50.0)) * 0.7);
                lit = 0.5 + 0.5 * sign(MOONSIDE) * dx / (0.02 * high);
            } else if (kind < 4.5) {
                // Dry grass through the snow, a little bent by the wind.
                float high = (0.05 + 0.15 * s + 0.07 * seed) * GRASS;
                h = up / max(high, 1e-3);
                if (h > 1.0 || h < -0.1 || abs(dx) > 0.2) continue;
                for (int b = 0; b < 7; b++) {
                    vec3 r = hash31(seed * 91.0 + float(b) * 1.7 + s * 13.0);
                    float tip = 0.45 + 0.55 * r.z, k = max(h, 0.0) / tip;
                    float x = (r.x - 0.5) * 0.035 + ((r.y - 0.42) * 0.19 + 0.015 * sin(TIME * 1.9 + r.x * 9.0)) * k * sqrt(k) * tip;
                    in_ = max(in_, clamp((0.0038 * (1.15 - k) - abs(dx - x)) / soft + 0.40, 0.0, 1.0) * step(k, 1.0));
                }
                in_ *= 0.70 * smoothstep(-0.02, 0.25, h);
                skin = mix(vec3(0.11, 0.10, 0.08), vec3(0.55, 0.60, 0.66), smoothstep(0.3, 1.0, h) * SNOW);
            } else {
                if (MARKS <= 0.0) continue;
                if (seed < 0.40) {                                            // an old lone birch
                    float high = 2.1 * TALL;
                    h = up / high;
                    if (h > 1.0 || h < -0.1) continue;
                    vec2 b = birch(dx, h, high * 1.0, seed + 0.3, soft);
                    in_ = b.x; frost = b.y * 1.4;
                    skin = vec3(0.45, 0.47, 0.50);
                } else if (seed < 0.75) {                                     // a cabin, somebody home
                    float roof = 0.30 + 0.24 * (1.0 - abs(dx) / 0.36), wall = step(abs(dx), 0.29) * step(up, 0.33);
                    float eave = clamp((roof - up) / soft + 0.5, 0.0, 1.0) * step(abs(dx), 0.36) * step(0.24, up);
                    in_ = max(wall, eave);
                    skin = eave > 0.5 && up > roof - 0.07 ? vec3(0.70, 0.78, 0.90) : vec3(0.035, 0.028, 0.024);
                    vec2 w = abs(vec2(dx - 0.09, up - 0.17)) - vec2(0.045, 0.05);
                    float pane = 1.0 - smoothstep(-soft, soft, max(w.x, w.y));
                    pane *= smoothstep(0.004, 0.008, abs(dx - 0.09));
                    own_ = vec3(1.0, 0.56, 0.20) * (pane * 0.55 + 0.018 * exp(-length(vec2(dx - 0.09, (up - 0.12) * 1.6)) * 7.0)) * MARKS;
                    h = 0.5;
                } else {                                                      // a road sign: it throws the light back
                    vec2 c = vec2(dx, up - 0.74);
                    float board = 0.15 - abs(c.x) - abs(c.y), post = step(abs(dx), 0.012) * step(up, 0.74);
                    float face = clamp(board / soft + 0.5, 0.0, 1.0);
                    in_ = max(face, post);
                    skin = vec3(0.10);
                    own_ = vec3(1.0, 0.68, 0.14) * face * smoothstep(0.010, 0.016, abs(board - 0.022)) * (0.018 + 0.10 * rung) * MARKS;
                    h = 0.5;
                }
            }
            in_ *= ground;
            frost *= ground * SNOW * 2.0;

            // Snow lies on the top of each bough; the moon catches one side; the sky glows on all of it a little, and
            // for a moment, as it sounds, more.
            skin = mix(skin, vec3(0.62, 0.70, 0.80), clamp(lie, 0.0, 1.0) * 0.85);
            vec3 light = green * AURORA * 0.065 * (0.35 + 0.65 * h) * (1.0 + 3.5 * CATCH * rung)
                       + moonlight * clamp(lit, 0.0, 1.0) * abs(MOONSIDE) + night * (1.0 + 1.2 * CATCH * rung);
            vec3 ink = skin * light * in_ + own_ * ground;
            float veil = clamp(frost, 0.0, 0.6) * (1.0 - in_);
            ink += vec3(0.80, 0.88, 0.98) * (light * 1.5 + night) * veil;
            // What the blow shakes off it sifts down.
            float fall = SHED * s * smoothstep(0.02, 0.18, age) * exp(-max(age, 0.0) * 1.5) * step(0.0, age) * step(kind, 3.5);
            if (fall > 0.01) {
                float drop = up + age * 0.28, n = snoise(vec2(dx * 7.0 + age * 0.9, drop * 5.0) + seed * 40.0) + 0.5 * snoise(vec2(dx * 19.0, drop * 15.0));
                float dust = fall * smoothstep(0.1, 1.1, n + 0.35) * exp(-dx * dx * 9.0) * smoothstep(-0.05, 0.10, up) * smoothstep(1.3, 0.2, up) * 0.55;
                ink += vec3(0.70, 0.80, 0.92) * (green * AURORA * 0.10 + night * 1.6) * dust * (1.0 - in_);
                veil = max(veil, dust * 0.5);
            }
            col += ink * (1.0 - cover);
            cover += clamp(in_ + veil, 0.0, 1.0) * (1.0 - cover);
        }
    }
    o = vec4(col * BRIGHTN, cover * (1.0 - uAdd)) * uOpacity;
}
