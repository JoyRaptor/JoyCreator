// NORTHERN LIGHTS, the map: where the curtains stand. An aurora is a set of thin sheets of light standing on a level
// some 100 km up, so this draws that level as it is seen from the ground: near the horizon the sheets are far away and
// pressed together, overhead they are close. borealis.frag then raises every point of it up its field line.
//   r = light per unit of height, g = how tall the light stands here, b = the note that lives here, a = how fierce
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define DRIFT    uP[0].x
#define SCALE    uP[0].y
#define HORIZON  skyline(uP[1].x)
#define FOLDS    uP[1].y
#define SHEETS   uP[1].z
#define THICK    uP[1].w
#define TALL     uP[2].x
#define RAYS     uP[2].y
#define FINE     uP[2].z
#define OVERHEAD uP[3].z
#define BREAKS   uP[3].w
#define SHIMMER  uP[4].x
#define NOTES    uP[4].z
#define RIPPLE   uP[4].w

const float GAP = 0.6;

void main() {
    float e = vPos.y - HORIZON;
    if (e < 0.004) { o = vec4(0.0); return; }
    vec2 texel = viewBox().zw * 2.0 / vec2(textureSize(uHist, 0).x * 4, 256.0);
    float t = TIME * DRIFT * 0.05 + LEVELACC * 0.012;
    float far = OVERHEAD / e;                          // how far off the sheet's foot stands
    vec2 g = vec2(vPos.x * far, far) * SCALE + uSeed * 3.7;

    // The sheets bend: long lazy arcs, then folds that double back on themselves, then small curls the mids stir.
    vec2 q = g;
    q.y += FOLDS * 0.62 * snoise(vec2(g.x * 0.21 + t * 0.6, t * 0.31));
    vec2 b = g * 0.43;
    q += FOLDS * 0.5 * vec2(snoise(b + vec2(t, 3.1)), snoise(b + vec2(9.2, -t * 0.8)));
    b = q * 1.25;
    q += FOLDS * (0.11 + 0.07 * MID) * vec2(snoise(b + vec2(-t * 1.9, 1.7)), snoise(b + vec2(5.3, t * 1.6)));

    float gap = 2.6 / max(SHEETS, 0.5);
    float s = q.y / gap, id = floor(s);
    float off = (fract(s) - 0.5) * gap, d = abs(off);
    float h = hash11(id * 1.7 + uSeed + 3.0);
    float a = q.x - vPos.x * off + id * 17.3;          // the way along this sheet, at the sheet itself

    // Nowhere thinner than the map can show, or than the gap between two looks of borealis.frag (STEPS of them up a
    // curtain 1.9 * TALL high); what is widened keeps its light.
    float w = 0.05 * THICK * (0.7 + 0.6 * h);
    float grain = texel.y * far / e * SCALE, looks = GAP * e * 1.9 * TALL / 32.0 / texel.y;
    float wide = sqrt(w * w + grain * grain * (1.6 + looks * looks));
    float sheet = exp(-d * d / (wide * wide)) + 0.10 * exp(-d / (wide * 3.5));

    // Alive in some stretches, asleep in others.
    float alive = smoothstep(-0.55 + BREAKS * 0.75, 0.55 + BREAKS * 0.35, snoise(vec2(a * 0.19 - t * 0.5, id * 5.1 + t * 0.4)) + 0.25);
    alive *= 0.55 + 0.9 * h;

    // Rays: threads of light side by side in the sheet, drifting along it, fine ones only as far as the map can show.
    float tx = texel.x * far * SCALE;
    float f1 = 3.1 * FINE, f2 = 8.3 * FINE, f3 = 21.0 * FINE;
    float r1 = snoise(vec2(a * f1 + t * 2.3, t * 1.1 + id)) * smoothstep(0.9, 0.3, tx * f1);
    float r2 = snoise(vec2(a * f2 - t * 3.1, t * 1.7 + id * 2.0)) * smoothstep(0.7, 0.25, tx * f2);
    float r3 = snoise(vec2(a * f3 + t * 4.7, t * 3.0 + id * 3.0)) * smoothstep(0.7, 0.25, tx * f3);
    float ray = 0.5 + 0.30 * r1 + 0.26 * r2 + 0.20 * r3 * (0.6 + SHIMMER * HIGH * 1.6);
    ray = max(ray, 0.0);
    float rayed = mix(1.0, ray * ray * 2.9, RAYS);

    // Each stretch of a sheet belongs to a note: where the song is playing, it burns.
    float note = abs(fract(a * 0.085 + h) * 2.0 - 1.0) * 0.78 + 0.02;
    // (over the last third of a second, so a note swells and fades instead of blinking)
    float n = 0.0;
    for (int i = 0; i < 4; i++) n += hist(note - 0.02, 0.04 * float(i)) + hist(note + 0.02, 0.04 * float(i) + 0.02);
    n *= 0.125;
    float sung = mix(1.0, 0.42 + 1.5 * n, NOTES);

    // A kick sends a swell of light out along them.
    float swell = 0.0;
    for (int i = 0; i < 3; i++) {
        float age = shockAge(i), at = abs(vPos.x) - age * 1.5;
        swell += exp(-at * at * 6.0) * exp(-age * 1.6) * smoothstep(0.0, 0.22, age);   // it rises, it does not flash
    }

    float light = sheet * alive * rayed * sung * (1.0 + RIPPLE * swell);
    float air = exp(-far * 0.11) * smoothstep(0.02, 0.22, e);   // thick air near the horizon
    o = vec4(light * air * OVERHEAD * SCALE / (e * wide) * 0.055,
             0.55 + 0.45 * alive + 0.30 * r1 * RAYS + 0.5 * n * NOTES,
             note,
             clamp(light * 0.8, 0.0, 1.5));
}
