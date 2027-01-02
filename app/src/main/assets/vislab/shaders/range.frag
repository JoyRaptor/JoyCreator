// SNOW MOUNTAINS: real land seen from a road at night (range_map.frag makes it, range_seen.frag says what shows).
// Snow where it can lie, rock where it is too steep, black spruce below; lit by the aurora overhead, a low moon from
// the side and the stars, with cold haze between the ranges. Paint: it hides the sky behind it.
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;
uniform sampler2D uMap2;

#define BRIGHTN  uP[0].z
#define PALSHIFT uP[0].w
#define HORIZON  skyline(uP[1].x)
#define SPEEDK   (PARTS > 0.0 ? songSpeed(uP[1].z) : uP[1].z)
#define SNOW     uP[2].z
#define HAZE     uP[2].w
#define EYE      uP[3].z
#define AURORA   uP[4].x
#define MOON     uP[4].y
#define MOONSIDE uP[4].z
#define PULSE    uP[4].w
#define HUESPIN  uP[5].x
#define MIST     uP[5].y
#define PARTS    uP[5].z

// How far off a row of the map is: 1.2 at the road to 60 at the last range, most of the rows spent on the mountains.
float zOf(float v) { return 1.2 * exp(3.912 * (1.0 - pow(max(1.0 - v, 0.0), 2.2))); }

void main() {
    vec2 p = vPos;
    float rows = float(textureSize(uMap0, 0).y), x = viewUv(p).x;
    float sky = textureLod(uMap2, vec2(x, (rows - 0.5) / rows), 0.0).r;
    float inside = clamp((sky - p.y) / uPx + 0.5, 0.0, 1.0);
    if (inside <= 0.0) { o = vec4(0.0); return; }

    // The nearest row whose edge reaches this high.
    float y = min(p.y, sky - 1e-4);
    int lo = 0, hi = int(rows) - 1;
    for (int i = 0; i < 9; i++) {
        int mid = (lo + hi) / 2;
        if (textureLod(uMap2, vec2(x, (float(mid) + 0.5) / rows), 0.0).r >= y) hi = mid; else lo = mid + 1;
        if (lo >= hi) break;
    }
    float row = float(hi), part = 1.0;
    float edge = textureLod(uMap2, vec2(x, (row + 0.5) / rows), 0.0).g;
    if (hi > 0) {
        float before = textureLod(uMap2, vec2(x, (row - 0.5) / rows), 0.0).g;
        part = edge > before ? clamp((y - before) / (edge - before), 0.0, 1.0) : 0.0;   // over the crest itself: this side of it
    }
    float v = (row - 0.5 + part) / rows;
    vec4 g = textureLod(uMap0, vec2(x, v), 0.0), s = textureLod(uMap2, vec2(x, v), 0.0);
    float z = zOf(v);
    // Nearer than the map begins, the plain simply runs on towards us.
    float first = textureLod(uMap2, vec2(x, 0.5 / rows), 0.0).g;
    if (y < first) z = zOf(0.5 / rows) * (HORIZON - first) / max(HORIZON - y, 1e-3);
    vec2 w = vec2(p.x * z + (PARTS > 0.0 ? uScoreNow.w : TIME) * SPEEDK, z) + uSeed * vec2(31.7, 13.1);
    float h = EYE + (y - HORIZON) * z;                          // how high up the land this is

    // Up close the ground has more to it than the map holds.
    float fine = smoothstep(2.5, 0.6, uPx * z * 9.0);
    // Wind-packed snow: long low drifts lying one way, and a fine crust on them close by.
    vec2 blown = rot2(0.5) * w;
    float drift = smoothstep(7.0, 2.0, z);
    vec2 lean = s.ba + fine * 0.07 * vec2(snoise(w * vec2(2.9, 1.9)), snoise(w * vec2(2.3, 2.7) + 9.0))
              + drift * 0.30 * vec2(snoise(blown * vec2(0.7, 2.1)), 1.3 * snoise(blown * vec2(0.6, 2.4) + 4.0));
    float mount = smoothstep(2.2, 5.0, h);
    // Gullies and ribs run down a face, so their grain is fine across and long downhill.
    vec2 rib = vec2(w.x * 1.25 + h * 0.22, h * 0.17 + z * 0.22);
    float crag = (snoise(rib) * 0.65 + snoise(rib * 2.3 + 3.0) * 0.35) * mount * (1.0 - smoothstep(0.10, 0.30, uPx * z));
    lean += vec2(0.30 * crag, 0.0);
    vec3 n = normalize(vec3(-lean.x, 1.0, -lean.y));

    float lies = smoothstep(0.34, 0.60, n.y + 0.16 * crag + (SNOW - 0.6) * 0.6);
    float wood = clamp(g.b * smoothstep(-0.05, 0.03, h - g.g + 0.04), 0.0, 1.0);
    vec3 snow = vec3(0.80, 0.88, 1.0), rock = vec3(0.25, 0.27, 0.31);
    // Too steep to hold it all, a face still catches snow on its ledges.
    float ledge = smoothstep(-0.2, 1.0, snoise(vec2(rib.x * 0.8, h * 1.5 + 1.4 * crag + w.x * 0.15))) * mount * (1.0 - smoothstep(0.06, 0.20, uPx * z));
    lies = max(lies, 0.34 * ledge * (0.6 + 0.8 * crag) * smoothstep(0.0, 0.5, SNOW));
    vec3 skin = mix(rock, snow, lies * step(0.01, SNOW));
    skin = mix(skin, vec3(0.018, 0.026, 0.028), wood * 0.94);

    // Three lights, all faint: the aurora from over the land, a low moon from the side, the stars from everywhere.
    // Light off a whole sky of it is paler than the curtains themselves.
    vec3 green = mix(palw(0.06 + PALSHIFT + TIME * HUESPIN), vec3(0.52, 0.66, 0.80), 0.62);
    float beat = 1.0 + PULSE * (0.3 * LEVEL + 0.9 * ENERGY - 0.40);
    float over = pow(clamp(0.45 + 0.55 * dot(n, normalize(vec3(0.0, 0.8, 0.6))), 0.0, 1.0), 2.0);
    vec3 moonAt = normalize(vec3(MOONSIDE, 0.42, -0.30));
    float moon = max(dot(n, moonAt), 0.0);
    vec3 light = green * AURORA * 0.060 * over * beat
               + vec3(0.55, 0.70, 1.0) * MOON * 0.15 * moon
               + vec3(0.36, 0.45, 0.64) * 0.066 * (0.75 + 0.25 * n.y) * (1.0 + 0.35 * crag)
               + vec3(0.40, 0.50, 0.66) * 0.060 * (1.0 - n.y);   // and what the snow below throws back up a steep face
    vec3 col = skin * light * (1.0 - 0.45 * smoothstep(3.2, 1.2, z));   // by the road the trees shade the snow

    // Cold air: each range paler than the one before it, and mist lying in the low ground between them.
    vec3 air = green * 0.022 * AURORA * beat + vec3(0.10, 0.17, 0.30) * 0.070;
    float thick = 1.0 - exp(-HAZE * (z * 0.013 + MIST * 0.060 * (z - 3.0) * exp(-max(h, 0.0) * 0.42) * smoothstep(3.0, 14.0, z)));
    col = mix(col, air, clamp(thick, 0.0, 1.0));

    o = vec4(col * BRIGHTN * inside, inside * (1.0 - uAdd)) * uOpacity;
}
