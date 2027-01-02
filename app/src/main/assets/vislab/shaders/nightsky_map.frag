// NIGHT SKY, the map: the faint, wide things. The Milky Way with its dust, and the last light low on the horizon.
//   rgb = light, a = how thick the Milky Way is here (small stars gather in it)
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define PALSHIFT uP[0].w
#define MILKY    uP[1].w
#define TILT     uP[2].x
#define HUESPIN  uP[2].z
#define HORIZON  skyline(uP[3].x)
#define DUSK     uP[3].y

void main() {
    vec2 p = vPos;
    float up = max(p.y - HORIZON, 0.0);
    vec3 col = vec3(0.034, 0.047, 0.072) * DUSK * (0.16 + 0.55 * exp(-up * 1.5) + 0.5 * exp(-up * 5.0));

    vec2 q = rot2(TILT * 1.5708) * (p - vec2(0.25, 0.35)) + uSeed;
    float across = q.y - uSeed + 0.16 * snoise(vec2(q.x * 0.5, 3.0));
    float cloud = 0.5 + 0.5 * fbm2(q * vec2(1.5, 2.6), 5);
    float lanes = smoothstep(0.05, 0.75, 0.5 + 0.5 * fbm2(q * vec2(1.9, 4.6) + 9.0, 5) + abs(across) * 1.3);
    float band = exp(-across * across * 9.0) * (0.35 + 0.95 * cloud) * lanes;
    float core = exp(-across * across * 30.0) * cloud * lanes;
    col += MILKY * (vec3(0.50, 0.60, 0.85) * band * 0.022 + vec3(0.95, 0.75, 0.62) * core * 0.014);
    o = vec4(col, clamp(band * MILKY, 0.0, 1.0));
}
