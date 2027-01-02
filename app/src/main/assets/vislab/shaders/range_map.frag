// SNOW MOUNTAINS, map 1: the land itself. Across is the way we look, up the map is further off (each row up to 2 percent
// further), so a column of it is everything one column of the picture can see. Plains by the road, wooded hills behind
// them, then the peaks. We drive along x; the land stands still and the song decided its shape as it came into view.
//   r = height with its trees, g = height of the ground, b = how wooded, a = how loud the song was when it was made
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define HEIGHT   uP[0].y
#define SPEEDK   (PARTS > 0.0 ? songSpeed(uP[1].z) : uP[1].z)
#define PEAKS    uP[1].y
#define HILLS    uP[1].w
#define CRAGS    uP[2].x
#define FOREST   uP[2].y
#define SOUND    uP[3].x
#define LIVE     uP[3].y
#define DIST     uP[3].w
#define PARTS    uP[5].z

// How far off a row of the map is: 1.2 at the road to 60 at the last range, most of the rows spent on the mountains.
float zOf(float v) { return 1.2 * exp(3.912 * (1.0 - pow(max(1.0 - v, 0.0), 2.2))); }

// Soft random hills, -1..1, with their slope: x = height, yz = how it changes along each axis.
vec3 hills(vec2 p) {
    vec2 i = floor(p), f = p - i;
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0), du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    vec2 g00 = hash22(i) * 2.0 - 1.0, g10 = hash22(i + vec2(1.0, 0.0)) * 2.0 - 1.0;
    vec2 g01 = hash22(i + vec2(0.0, 1.0)) * 2.0 - 1.0, g11 = hash22(i + 1.0) * 2.0 - 1.0;
    float a = dot(g00, f), b = dot(g10, f - vec2(1.0, 0.0)), c = dot(g01, f - vec2(0.0, 1.0)), d = dot(g11, f - 1.0);
    float k = a - b - c + d;
    float v = a + u.x * (b - a) + u.y * (c - a) + u.x * u.y * k;
    vec2 s = g00 + u.x * (g10 - g00) + u.y * (g01 - g00) + u.x * u.y * (g00 - g10 - g01 + g11)
           + du * (u.yx * k + vec2(b, c) - a);
    return vec3(v, s) * 1.5;
}

// One row of spruce tops: no two the same height, some missing.
float spruce(float u, float row) {
    float cell = floor(u), h = hash12(vec2(cell, row)), at = 0.5 + 0.3 * (hash12(vec2(row, cell)) - 0.5);
    float f = clamp(1.0 - abs(u - cell - at) * 2.3, 0.0, 1.0);
    return f * (h < 0.25 ? 0.25 : 0.25 + 0.75 * h * h);
}

// No crest stays level for long: where the land is the song's, each ridge rises to its own summits.
float summit(vec2 w) {
    float n = snoise(w * vec2(0.040, 0.027) + 9.0), c = 1.0 - sqrt(n * n + 0.020);
    return 0.74 + 0.46 * c * c;
}

// The hills between the plain and the mountains.
float hillAt(vec2 w) {
    vec2 h = w * 0.085 + vec2(3.3, 1.9);
    return max(0.5 + 0.5 * snoise(h) + 0.22 * snoise(h * 2.3 + 4.4), 0.0);
}

// Mountains: ridges whose small folds die out on steep ground, as water and ice leave them. The slope is carried
// along from fold to fold (`lean`), so a face stays a face and the detail gathers along the crests.
float peakAt(vec2 w, float deep, float rough) {
    float f = 0.024 * PEAKS / DIST, peak = 0.0;
    vec2 q = w * f, lean = vec2(0.0);
    q += 0.35 * vec2(snoise(q * 0.8 + 2.2), snoise(q * 0.8 + 8.8));   // ranges wander, they are not rows
    float steep = sqrt(max(HEIGHT, 1.0) * max(PEAKS, 1.0));    // the taller and closer the peaks, the rounder a crest has to be
    float amp = 0.44;
    mat2 turn = mat2(1.0);
    for (int i = 0; i < 6; i++) {
        vec3 n = hills(q);
        // A crest is rounded, the big ones most, so the slope turns over it instead of tearing the land in two.
        // And never narrower than the map can hold, or a ridge running away from us turns into a row of teeth.
        float blunt = 6.5 * f * deep * steep;
        blunt = min((i == 0 ? 0.030 : 0.012) + blunt * blunt, 0.25);
        float off = sqrt(n.x * n.x + blunt), crest = 1.0 / (1.0 - sqrt(blunt)), r = max(1.0 - off, 0.0) * crest;
        vec2 d = -2.0 * r * crest * (n.x / off) * n.yz;
        peak += amp * r * r * smoothstep(0.15, 0.05, f * deep * sqrt(steep)) / (1.0 + 0.9 * dot(lean, lean));
        lean += turn * d * amp;
        amp *= rough;
        f *= 1.97;
        q = rot2(0.63) * q * 1.97 + 5.3;
        turn = turn * rot2(-0.63);
    }
    float body = smoothstep(-0.8, 0.6, snoise(w * vec2(0.013, 0.010) / DIST + 5.0));   // massifs and passes
    return peak * (0.40 + 0.80 * body);
}

void main() {
    float z = zOf(vUv.y);
    float row = floor(gl_FragCoord.y);
    vec2 w = vec2(vPos.x * z + (PARTS > 0.0 ? uScoreNow.w : TIME) * SPEEDK, z) + uSeed * vec2(31.7, 13.1);
    float grain = viewBox().z * 2.0 / 640.0 * z;        // how wide one column is out there
    float deep = (zOf(vUv.y + 1.0 / 384.0) - z) * sqrt(1.0 + vPos.x * vPos.x);   // and how far on the next row is

    // When did this place come into view, and how did the song sound then? Standing still, it keeps a made-up past.
    float speed = abs(SPEEDK);
    float in_ = (EXT.x - vPos.x * (SPEEDK < 0.0 ? -1.0 : 1.0)) * z / max(speed, 0.02);
    // A mountain is as wide as a phrase of the song, a hill as a bar: each depth listens over its own stretch.
    vec4 heard = land(in_, (0.5 + 0.24 * z) / max(speed, 0.15));
    float loud = smoothstep(0.12, 0.72, heard.w), low = heard.x, keen = heard.z;
    float made = SOUND * smoothstep(0.0, 0.05, speed);
    float lift = mix(1.0, 0.38 + 1.15 * loud, made);
    float swell = mix(1.0, 0.45 + 1.2 * low, made);
    // And it breathes: the bass lifts the middle of the view, the mids either side, the highs the far ends.
    float away = abs(vPos.x / EXT.x), lowAt = exp(-away * away * 9.0), highAt = smoothstep(0.35, 1.0, away);
    float live = 1.0 + LIVE * 0.6 * (mix(mix(MID, BASS, lowAt), HIGH, highAt) - 0.3);
    float flat_ = 1.0, other = 0.0;       // other: how much of the next country shows here
    vec2 wa = w, wb = w;
    if (PARTS > 0.0) {
        // The land is the song's own plan: each passage a country of its own, as high as the passage is big and deep,
        // melting into the next. One that returns brings the same mountains back.
        float at = songAt(vPos.x, z, SPEEDK), side = SPEEDK < 0.0 ? -1.0 : 1.0, go = max(abs(SPEEDK), 0.05);
        at += 2.2 * snoise(vec2((uScoreNow.w + at) * 0.06, z * 0.10)) * smoothstep(3.0, 14.0, z);   // no border runs straight
        float c = floor((at + uScoreNow.y) / 0.5), in2 = at + uScoreNow.y - c * 0.5;
        vec4 part = scoreAt(16, 512.0 + c);
        float into = part.z + in2, left = part.w - in2;
        bool fore = into < left;
        vec4 next = scoreAt(16, 512.0 + c + (fore ? -part.z * 2.0 - 1.0 : part.w * 2.0));
        float t = clamp(0.5 + 0.5 * min(into, left) / clamp(0.5 * (into + left), 0.5, 9.0), 0.0, 1.0);
        other = into < 0.0 ? 0.0 : 1.0 - t * t * (3.0 - 2.0 * t);
        float stand = uScoreNow.z * (EXT.x * z + 0.35);     // only heard, the land is made at the edge but stands where it stands
        wa.x = (into * go + stand + part.y * 137.0) * side + uSeed * 31.7;
        wb.x = ((fore ? next.z + 0.5 + into : next.z - left) * go + stand + next.y * 137.0) * side + uSeed * 31.7;
        float size = scoreHalf(16, at).x;
        vec4 h4 = scoreHalf(15, at);
        loud = mix(loud, size, PARTS);
        lift = mix(lift, smoothstep(0.02, 0.55, size) * (0.22 + 1.0 * size), PARTS);
        swell = mix(swell, (0.10 + 1.15 * h4.y + 0.25 * h4.z) * smoothstep(0.0, 0.25, h4.x), PARTS);
        flat_ = mix(1.0, smoothstep(0.0, 0.3, h4.x), PARTS);
    }

    // The plain, then hills, then mountains. DIST brings the mountains nearer or sends them off.
    float n1 = snoise(w * 0.13), n2 = snoise(w * 0.37 + 7.1);
    float ground = (0.16 * n1 + 0.06 * n2) * (0.35 + 0.65 * flat_);
    float hz = smoothstep(2.6, 11.0, z);
    float hill = hillAt(wa);
    if (other > 0.0) hill = mix(hill, hillAt(wb), other);
    ground += hz * HILLS * 1.5 * hill * swell;

    float mz = smoothstep(11.0 * DIST, 36.0 * DIST, z);
    float peak = 0.0;
    if (mz > 0.0) {
        float rough = 0.44 + 0.12 * CRAGS + 0.08 * made * (keen - 0.3);
        peak = peakAt(wa, deep, rough);
        if (PARTS > 0.0) peak *= mix(1.0, summit(wa), PARTS);
        if (other > 0.0) peak = mix(peak, peakAt(wb, deep, rough) * mix(1.0, summit(wb), PARTS), other);
        peak *= lift * live;
    }
    ground += mz * HEIGHT * 29.0 * DIST * peak;

    // Spruce: a row of them at every depth, thick on the hills, thinning out up the mountains.
    float line = 2.4 + 1.3 * n2;
    float wood = smoothstep(3.6, 7.0, z) * smoothstep(line + 1.8, line - 0.8, ground) * smoothstep(-0.55, 0.20, n2 + 0.6 * n1 + FOREST * 1.3 - 0.9);
    wood *= step(0.01, FOREST) * flat_;
    float far = smoothstep(0.35, 0.9, grain / 0.11), high = 0.30 + 0.010 * z;
    float tree = max(spruce(w.x / 0.13 + row * 7.37, row), spruce(w.x / 0.21 + row * 3.11, row + 40.0) * 1.25);
    tree = wood * high * mix(tree, 0.42, far);
    o = vec4(ground + tree, ground, wood, loud);
}
