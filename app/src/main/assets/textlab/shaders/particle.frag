// One particle's picture (premultiplied; uPCol.a decides how much it hides versus adds).
in vec2 vQ;
in float vAge;
in float vBright;
in float vRand;
in float vSeed;
in vec2 vAux;
out vec4 o;
uniform vec4  uPKind;    // shape, twinkle, glint, seed
uniform vec4  uPLife;    // seconds, size em, size at the end, stretch
uniform vec3  uPColA;    // when born
uniform vec3  uPColB;    // when old
uniform vec4  uPCol;     // gain, fade-in share of life, fade-out share of life, 0 = pure light .. 1 = paint
// A leaf's outline: u 0 at the stalk .. 1 at the tip, v across. How far inside it this point is.
float leafIn(float u, float v) {
    if (u < 0.0 || u > 1.0) return -1.0;
    float w = 0.62 * sin(PI * pow(u, 0.72)) * (1.0 - 0.3 * u);       // widest a third of the way along, drawn to a point
    return max(w, 0.04 * step(u, 0.25)) - abs(v);                     // and a short stalk
}
// Five petals round a middle.
float petalsIn(vec2 q) { return 0.5 + 0.42 * abs(cos(atan(q.y, q.x) * 2.5)) - length(q); }
// P045 A MUSHROOM: u 0 at its foot .. 1 at the top of its cap, v across. A stem that thins upward, under a dome.
float mushIn(float u, float v) {
    float stem = min(min(0.12 * (1.0 - 0.25 * u) - abs(v), 0.62 - u), u + 0.02);
    float cap = min((1.0 - length(vec2((u - 0.6) / 0.36, v / 0.62))) * 0.3, (u - 0.56) * 1.5);   // flat gills underneath
    return max(stem, cap);
}
// P045 A GRASS TUFT: four tapering blades fanned out from one foot, each curling outward. Also which blade
// (0..1 up it) the point is on, for the tone.
float grassIn(float u, float v, float seed, out float up) {
    float d = -1.0;
    up = 0.0;
    for (int j = 0; j < 4; j++) {
        float hj = hash11(seed + float(j) * 3.7);
        float len = 0.62 + 0.38 * hj, t = u / len;
        if (t < 0.0 || t > 1.0) continue;
        float lean = (float(j) - 1.5) * 0.3 + (hj - 0.5) * 0.25;
        float dj = 0.12 * (1.0 - t) + 0.01 - abs(v - lean * t * (1.0 + 0.9 * t));
        if (dj > d) { d = dj; up = t; }
    }
    return d;
}
// P045 A FROST crystal: six arms, each with two pairs of side branches, round a small hexagonal heart.
float frostIn(vec2 q) {
    float r = length(q), k = TAU / 6.0;
    float aa = mod(atan(q.y, q.x) + k * 0.5, k) - k * 0.5;
    vec2 p = vec2(cos(aa), abs(sin(aa))) * r;                       // along the nearest arm, across it (both sides alike)
    float arm = min(0.09 * (1.0 - 0.5 * p.x) - p.y, 0.95 - p.x);
    for (int b = 0; b < 2; b++) {
        float at = b == 0 ? 0.34 : 0.6, bl = b == 0 ? 0.3 : 0.19;
        vec2 s = p - vec2(at, 0.0);
        float along = dot(s, vec2(0.5, 0.866)), across = abs(s.x * 0.866 - s.y * 0.5);
        arm = max(arm, min(0.065 * (1.0 - along / bl * 0.6) - across, min(along + 0.03, bl - along)));
    }
    return max(arm, 0.2 - r);
}

void main() {
    float r = length(vQ);
    int kind = int(uPKind.x + 0.5);
    float m;
    if (kind == 1) {
        // a lens glint: a pin of light with one long thin ray sideways and a short one upright
        vec2 q = abs(vQ);
        float across = exp(-q.y * 70.0) * pow(1.0 - q.x, 2.5);
        float upright = exp(-q.x * 70.0) * pow(1.0 - min(q.y * 2.2, 1.0), 2.5) * 0.55;
        m = across + upright + exp(-r * r * 90.0) * 2.2;
    } else if (kind == 2) {
        // a drop: dark where it faces the lamp, a bright crescent on the far side, one hard glint
        float body = smoothstep(1.0, 0.86, r);
        float far = smoothstep(0.1, 0.95, dot(vQ, vec2(0.55, -0.83))) * smoothstep(0.35, 0.95, r);
        float glintDot = exp(-dot(vQ - vec2(-0.36, 0.42), vQ - vec2(-0.36, 0.42)) * 40.0);
        m = body * (0.22 + 1.1 * far) + glintDot * 2.5 * body;
    } else if (kind == 3) {
        m = exp(-vQ.y * vQ.y * 9.0) * (1.0 - smoothstep(0.5, 1.0, abs(vQ.x))) * exp(-r * r * 1.2);
    } else if (kind == 5) {
        // a bolt of lightning: a hair-thin white-hot path that jags more the further it gets from where it
        // left the metal, forks once, and strikes again along a new path a few times before it dies
        float u = vQ.x * 0.5 + 0.5, v = vQ.y;
        float strike = floor(vAge * 5.0), sd = vSeed + strike * 7.31;
        float env = min(u * 5.0, 1.0);
        float path = ((vnoise(vec2(u * 4.0, sd)) - 0.5) * 1.1 + (vnoise(vec2(u * 11.0, sd + 9.0)) - 0.5) * 0.5
                    + (vnoise(vec2(u * 29.0, sd + 4.0)) - 0.5) * 0.2) * env;
        float em = 0.4 * uPLife.y * (0.45 + 1.1 * vRand);                  // one unit across the bolt's picture, in em
        float thin = 1.0 - 0.6 * u;
        float d1 = abs(v - path) * em;
        float core = (exp(-d1 / (0.0022 * thin)) + 0.22 * exp(-d1 / 0.01)) * (1.0 - u * u);
        float u0 = 0.25 + 0.4 * hash11(sd * 3.3), side = hash11(sd * 5.1) < 0.5 ? -1.0 : 1.0;
        float path2 = path + side * max(u - u0, 0.0) * 1.1 + (vnoise(vec2(u * 17.0, sd + 21.0)) - 0.5) * 0.3 * step(u0, u);
        float d2 = abs(v - path2) * em;
        core += (exp(-d2 / 0.0016) + 0.15 * exp(-d2 / 0.008)) * step(u0, u) * (1.0 - smoothstep(u0, min(u0 + 0.45, 1.0), u)) * 0.6;
        float live = step(0.35, hash11(sd * 1.7));                       // between strikes there is nothing
        m = core * live * (0.5 + 0.5 * hash11(sd * 2.9)) * smoothstep(1.0, 0.75, abs(v)) * 3.0;
    } else if (kind == 8) {
        // a RIVET: a domed head lit from the upper left, rusted like the plate it holds; it sits in a ring of
        // shade and throws a small shadow
        float fw8 = fwidth(vQ.y) * 1.5, rr = length(vQ) / 0.72;
        float head = smoothstep(1.0, 1.0 - fw8 / 0.72, rr);
        vec3 nr = normalize(vec3(vQ / 0.72 * 0.9, sqrt(max(1.0 - rr * rr, 0.0)) + 0.3));
        float ndl8 = max(dot(nr, normalize(vec3(-0.55, 0.6, 0.6))), 0.0);
        float mott = tnoise(vQ * 2.6 + vSeed);
        vec3 tone8 = mix(uPColB, uPColA, mott) * (0.2 + 1.0 * ndl8) + vec3(1.0, 0.9, 0.75) * pow(ndl8, 14.0) * 0.16;
        tone8 *= 1.0 - 0.4 * smoothstep(0.75, 1.0, rr);
        float shade8 = max(smoothstep(1.4, 1.0, rr) * 0.5, smoothstep(1.0, 0.75, length(vQ - vAux) / 0.72) * 0.5);
        float k8 = head * vBright;
        o = vec4(tone8 * uPCol.x * k8, k8 + shade8 * vBright * (1.0 - head));
        return;
    } else if (kind == 6 || kind == 7) {
        // a LEAF (a pointed blade, folded a little along its midrib, veins swept forward, a waxy gleam)
        // or a BLOSSOM (five petals round a middle). Painted, not light; each throws a small shadow.
        float fw = fwidth(vQ.y) * 1.5, body, shadowM;
        vec2 qs = vQ - vAux;
        vec3 tone;
        if (kind == 6) {
            float u = vQ.x * 0.5 + 0.5, v = vQ.y, din = leafIn(u, v);
            body = smoothstep(0.0, fw, din);
            float rib = exp(-abs(v) / 0.035);
            float veins = smoothstep(0.8, 1.0, sin((u * 6.0 - abs(v) * 5.0) * TAU));
            tone = mix(uPColA, uPColB, vRand) * (v > 0.0 ? 1.12 : 0.78) * (0.8 + 0.35 * u)
                 * (1.0 - 0.3 * rib) * (1.0 - 0.13 * veins) * (0.72 + 0.28 * smoothstep(0.0, 0.2, din));
            tone += vec3(0.2, 0.26, 0.12) * exp(-sq((v - 0.22) / 0.12) - sq((u - 0.42) / 0.2)) * luma(uPColB) * 2.0;
            shadowM = smoothstep(0.0, fw * 4.0, leafIn(qs.x * 0.5 + 0.5, qs.y));
        } else {
            float din = petalsIn(vQ), rr = length(vQ);
            body = smoothstep(0.0, fw, din);
            tone = mix(uPColA * (0.72 + 0.38 * smoothstep(0.1, 0.8, rr)) * (0.88 + 0.12 * cos(atan(vQ.y, vQ.x) * 5.0)), uPColB, smoothstep(0.2, 0.13, rr));
            shadowM = smoothstep(0.0, fw * 4.0, petalsIn(qs));
        }
        float k6 = body * vBright;
        o = vec4(tone * uPCol.x * k6, k6 + shadowM * 0.42 * vBright * (1.0 - body));
        return;
    } else if (kind >= 9 && kind <= 11) {
        // P045 things that GROW along the letters (painted, each with a small shadow like a leaf's):
        // 9 a MUSHROOM (cap in colour A with pale spots of colour B, a cream stem, dark gills under the cap),
        // 10 a GRASS TUFT (colour A at the foot to colour B at the tips), 11 a FROST crystal (icy colour A,
        // colour B where its arms catch the light).
        float fw = fwidth(vQ.y) * 1.5, din, sdin;
        vec2 qs = vQ - vAux;
        vec3 tone;
        if (kind == 9) {
            float u = vQ.x * 0.5 + 0.5, v = vQ.y;
            din = mushIn(u, v);
            sdin = mushIn(qs.x * 0.5 + 0.5, qs.y);
            bool onCap = u > 0.56 && (1.0 - length(vec2((u - 0.6) / 0.36, v / 0.62))) * 0.3 > 0.12 * (1.0 - 0.25 * u) - abs(v) - 0.01;
            if (onCap) {
                vec2 cc = vec2((u - 0.6) / 0.36, v / 0.62);
                float dome = sqrt(max(1.0 - dot(cc, cc), 0.0));
                float lit = 0.55 + 0.45 * dot(normalize(vec3(cc.y, cc.x, dome + 0.2)), normalize(vec3(-0.5, 0.6, 0.65)));
                vec2 sp = vec2(u * 7.0, v * 6.0) + vSeed;
                vec2 cell = floor(sp), fr = fract(sp) - 0.5;
                float spot = smoothstep(0.22, 0.14, length(fr + (hash22(cell) - 0.5) * 0.4)) * step(0.45, hash11(dot(cell, vec2(1.7, 9.3))));
                tone = mix(uPColA * lit, uPColB * (0.75 + 0.3 * lit), spot * 0.9);
                tone *= 1.0 - 0.55 * smoothstep(0.06, 0.0, u - 0.56);                       // the gills' shade at its rim
            } else {
                tone = vec3(0.86, 0.8, 0.68) * (0.7 + 0.3 * smoothstep(-0.12, 0.12, v)) * (0.6 + 0.4 * smoothstep(0.62, 0.45, u));
            }
        } else if (kind == 10) {
            float up, sup;
            din = grassIn(vQ.x * 0.5 + 0.5, vQ.y, vSeed, up);
            sdin = grassIn(qs.x * 0.5 + 0.5, qs.y, vSeed, sup);
            tone = mix(uPColA * 0.7, uPColB, smoothstep(0.0, 1.0, up)) * (0.85 + 0.3 * vRand);
        } else {
            din = frostIn(vQ);
            sdin = frostIn(qs);
            float r = length(vQ);
            float glint = pow(max(sin(atan(vQ.y, vQ.x) * 3.0 + vSeed), 0.0), 8.0);
            tone = mix(uPColA, uPColB, sat(0.3 * (1.0 - r) + 0.7 * glint)) * (0.85 + 0.25 * (1.0 - r));
        }
        float body = smoothstep(0.0, fw, din), shadowM = smoothstep(0.0, fw * 4.0, sdin);
        float k9 = body * vBright;
        o = vec4(tone * uPCol.x * k9, k9 + shadowM * 0.42 * vBright * (1.0 - body));
        return;
    } else if (kind == 4) {
        // out of focus: a flat disc with a slightly brighter rim; the bigger, the fainter
        m = smoothstep(1.0, 0.86, r) * (0.55 + 0.45 * smoothstep(0.55, 0.95, r)) * (0.25 + 0.75 * (1.0 - vRand));
    } else {
        m = exp(-r * r * 5.5) * (1.0 - smoothstep(0.85, 1.0, r));
    }
    float fade = smoothstep(0.0, max(uPCol.y, 1e-3), vAge) * (1.0 - smoothstep(1.0 - max(uPCol.z, 1e-3), 1.0, vAge));
    vec3 col = mix(uPColA, uPColB, sat(vAge * (0.7 + 0.6 * vRand)));
    float k = m * fade * vBright;
    o = vec4(col * uPCol.x * k, sat(k) * uPCol.w);
}
