// BLOWN SNOW: loose snow the wind lifts off the plain and carries low across the ground, in thin streamers that run past
// and sink again. Silence is still air. A sound stirs it, from the side it comes in on; a great moment in the song (a
// passage much bigger than the last) sends a gust through. Light only, and little of it.
in vec2 vUv;
in vec2 vPos;
out vec4 o;

#define AMOUNT   uP[0].x
#define BRIGHTN  uP[0].y
#define PALSHIFT uP[0].z
#define HORIZON  skyline(uP[0].w)
#define SPEEDK   songSpeed(uP[1].x)
#define WIND     uP[1].y
#define STIR     uP[1].z
#define GUST     uP[1].w
#define LIFT     uP[2].x
#define EYE      uP[2].z
#define AURORA   uP[2].w
#define MOON     uP[3].x
#define HUESPIN  uP[3].w

void main() {
    vec2 p = vPos;
    if (p.y > HORIZON + 0.55) { o = vec4(0.0); return; }
    float way = SPEEDK < 0.0 ? -1.0 : 1.0;
    float run = uScoreNow.w * SPEEDK, gone = TIME * WIND * way;
    // The wind crosses the view in a little under two seconds and brings each sound with it.
    float late = clamp((EXT.x - p.x * way) / (2.0 * EXT.x), 0.0, 1.0);
    float heard = 0.0;
    for (int i = 0; i < 4; i++) heard += hist(0.18 + 0.2 * float(i), late * 0.85 + 0.02 * float(i)) * 0.25;
    float gust = GUST * scoreHalf(17, -late * 1.8).y;
    float stir = STIR * smoothstep(0.06, 0.55, heard) + 2.2 * gust;
    if (stir < 0.004) { o = vec4(0.0); return; }
    float sum = 0.0;
    for (int i = 0; i < 6; i++) {
        float fi = float(i), z = 1.25 * pow(1.55, fi);
        float up = (p.y - HORIZON + EYE / z) * z;
        float tall = (0.085 + 0.09 * gust) * LIFT * (1.0 + 0.25 * fi);
        if (up < -0.10 || up > tall * 5.0) continue;
        float x = p.x * z + run + fi * 17.7;
        // Long thin streamers; the wind leans them, and they break up as they rise.
        vec2 q = vec2((x + gone * (1.0 + 0.12 * fi)) * 0.50 - up * 1.1, up * 7.0 + 0.5 * snoise(vec2(x * 0.7 + gone * 0.6, fi * 3.1)) + fi * 9.1);
        float n = snoise(q) * 0.60 + 0.40 * snoise(q * vec2(3.1, 2.3) + vec2(gone * 0.4, TIME * 0.35));
        float patch_ = smoothstep(-0.35, 0.65, snoise(vec2((x + gone * 0.7) * 0.16, fi * 5.3 + TIME * 0.06)));
        float s = pow(smoothstep(-0.15, 0.85, n), 1.8) * patch_ * exp(-max(up, 0.0) / tall) * smoothstep(-0.10, 0.0, up);
        sum += s * (0.62 - 0.05 * fi);
    }
    vec3 green = mix(palw(0.06 + PALSHIFT + TIME * HUESPIN), vec3(0.52, 0.66, 0.80), 0.60);
    vec3 light = green * AURORA * 0.110 + vec3(0.55, 0.70, 1.0) * MOON * 0.13 + vec3(0.36, 0.45, 0.64) * 0.050;   // loose in the air it catches more than lying down
    float a = clamp(sum * stir * AMOUNT, 0.0, 1.0);
    o = vec4(light * a * BRIGHTN, a * 0.55 * (1.0 - uAdd)) * uOpacity;
}
