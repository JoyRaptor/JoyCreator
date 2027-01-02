// SNOW MOUNTAINS, map 2: map 1 in blocks of 16 rows, each block only the highest edge in it as the picture shows it, so
// the next map can look past a whole block at once.
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;

#define HORIZON  skyline(uP[1].x)
#define EYE      uP[3].z

// How far off a row of the map is: 1.2 at the road to 60 at the last range, most of the rows spent on the mountains.
float zOf(float v) { return 1.2 * exp(3.912 * (1.0 - pow(max(1.0 - v, 0.0), 2.2))); }

// A crest that falls between two rows is higher than either: the bend through three of them says by how much
// (twice what a smooth curve would give, for crests are sharper than that).
float crest(float a, float b, float c) {
    return a < b ? b + (a - c) * (a - c) / (4.0 * max(2.0 * b - a - c, 1e-5)) : b;
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    int rows = textureSize(uMap0, 0).y, from = at.y * 16;
    float top = -99.0, last = -99.0, mid = -99.0;
    for (int j = max(from - 2, 0); j < min(from + 17, rows); j++) {   // one more, for a crest on the last row
        float own = HORIZON + (texelFetch(uMap0, ivec2(at.x, j), 0).r - EYE) / zOf((float(j) + 0.5) / float(rows));
        if (j > from && mid >= own) top = max(top, crest(last, mid, own));
        if (j >= from && j < from + 16) top = max(top, own);
        last = mid;
        mid = own;
    }
    o = vec4(top, 0.0, 0.0, 1.0);
}
