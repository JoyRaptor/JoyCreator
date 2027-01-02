// POWER LINE: the poles along the road and the wires between them. A pole passes on each bar of the song, and the wires
// sag and lift with the tune. Where the tune is sounding now the wires catch a little light. Paint: it hides what is
// behind it, but a wire hides very little.
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define TALL     uP[0].x
#define BRIGHTN  uP[0].y
#define PALSHIFT uP[0].z
#define HORIZON  skyline(uP[0].w)
#define SPEEDK   songSpeed(uP[1].x)
#define DEPTH    uP[1].y
#define TUNE     uP[1].z
#define SAG      uP[1].w
#define WIRES    uP[2].x
#define THICK    uP[2].y
#define EYE      uP[2].z
#define AURORA   uP[2].w
#define MOON     uP[3].x
#define GLINT    uP[3].y
#define BLUR     uP[3].z
#define HUESPIN  uP[3].w
#define POLES    uP[4].x
#define SNOW     uP[4].y

// The tune at a moment, as one smooth line through its tenths of a second. x = how high, y = how surely it is there.
vec2 tune(float at) {
    float x = 512.0 + (at + uScoreNow.x) / 0.1 - 0.5, c = floor(x), t = x - c, u = 1.0 - t;
    vec4 w = vec4(u * u * u, 3.0 * t * t * t - 6.0 * t * t + 4.0, 3.0 * u * u * u - 6.0 * u * u + 4.0, t * t * t) / 6.0;
    return scoreAt(14, c - 1.0).xy * w.x + scoreAt(14, c).xy * w.y + scoreAt(14, c + 1.0).xy * w.z + scoreAt(14, c + 2.0).xy * w.w;
}

void main() {
    vec2 p = vPos;
    float z = DEPTH, speed = max(abs(SPEEDK), 0.05), way = SPEEDK < 0.0 ? -1.0 : 1.0;
    float up = (p.y - HORIZON + EYE / z) * z, at = songAt(p.x, z, SPEEDK);
    if (up < -0.2 || up > TALL * 1.6) { o = vec4(0.0); return; }
    float c = floor((at + uScoreNow.x) / 0.1), in_ = at + uScoreNow.x - c * 0.1;
    vec2 pole = in_ - scoreAt(14, 512.0 + c).zw;                 // seconds past the last pole, and (below 0) before the next
    float span = max(pole.x - pole.y, 0.3), s = clamp(pole.x / span, 0.0, 1.0);
    vec2 sung = tune(at);
    vec3 green = mix(palw(0.06 + PALSHIFT + TIME * HUESPIN), vec3(0.52, 0.66, 0.80), 0.45);
    float beat = 0.8 + 0.5 * ENERGY;
    vec3 col = vec3(0.0);
    float cover = 0.0, soft = uPx * z;

    // Poles first: they stand in front of their wires.
    float near = pole.x < -pole.y ? pole.x : pole.y, one = floor((uScoreNow.w + at - near) * 5.0 + 0.5);   // which pole
    float lean = (hash11(one * 0.37 + 11.0) - 0.5) * 0.05;       // they have stood here some winters
    float dx = near * speed * way - lean * up, a = abs(dx);
    float blur = soft + BLUR * speed * 0.006;
    float wood = clamp((0.0155 - 0.005 * up / TALL - a) / blur + 0.5, 0.0, 1.0) * step(up, TALL * 1.05);
    float arm = clamp((0.011 - abs(up - TALL * 0.95 - lean * dx)) / soft + 0.5, 0.0, 1.0) * clamp((0.16 - a) / blur + 0.5, 0.0, 1.0);
    float cups = clamp((0.014 - abs(up - TALL * 0.95 - 0.024)) / soft + 0.5, 0.0, 1.0) * clamp((0.007 - abs(abs(a - 0.08) - 0.065)) / blur + 0.5, 0.0, 1.0);
    float stand = max(max(wood, arm), cups) * POLES * smoothstep(-0.03, 0.03, up);
    float cap = SNOW * smoothstep(0.0, 0.012, up - TALL * 0.95) * arm;
    float rim = smoothstep(0.35, 1.0, -dx / 0.0155) * (1.0 - cap);   // the moon's edge on a round pole, frost on its weather side
    vec3 bark = mix(vec3(0.020, 0.018, 0.017) + vec3(0.20, 0.23, 0.27) * rim, vec3(0.62, 0.70, 0.80), cap);
    vec3 light = green * AURORA * 0.065 * beat + vec3(0.55, 0.70, 1.0) * MOON * 0.05 + vec3(0.36, 0.45, 0.64) * 0.05;
    col += bark * light * stand * 1.6;
    cover = stand;

    // Three wires. Each leaves one pole and comes to the next; between them the tune has it.
    float free_ = pow(max(4.0 * s * (1.0 - s), 0.0), 0.65);
    float ring = at > 0.0 ? exp(-at * 9.0) : exp(at * 2.2);       // sounding now, or just has
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        if (fi + 0.5 > WIRES) break;
        float y = TALL * 0.97 - fi * 0.075 - SAG * (0.10 + 0.02 * fi) * 4.0 * s * (1.0 - s);
        y += TUNE * (sung.x - 0.5) * sung.y * free_ * (0.46 - 0.10 * fi);
        float slope = length(vec2(1.0, clamp(dFdx(y) / max(dFdx(p.x * z), 1e-5), -6.0, 6.0)));
        float d = abs(up - y) / slope, w = 0.0034 * THICK;
        float line = clamp((w - d) / soft + 0.5, 0.0, 1.0) * min(1.0, w * 2.0 / soft + 0.35);
        float halo = exp(-d / (0.018 + soft)) * ring * sung.y * GLINT;
        vec3 wire = vec3(0.30, 0.34, 0.38) * (light * 1.5 + green * ring * sung.y * GLINT * 0.55);
        col += (wire * line + green * halo * 0.030) * (1.0 - cover);
        cover += line * 0.9 * (1.0 - cover);
    }
    o = vec4(col * BRIGHTN, cover * (1.0 - uAdd)) * uOpacity;
}
