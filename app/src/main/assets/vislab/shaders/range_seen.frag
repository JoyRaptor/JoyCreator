// SNOW MOUNTAINS, map 3: what can be seen of map 1. Row by row, the highest the land has reached on the picture so far
// (so range.frag can find the land behind any pixel in a few looks), and the way the ground leans there.
//   r = the highest edge up to this row, g = this row's own edge, b and a = slope across and away
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;
uniform sampler2D uMap1;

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
    ivec2 size = textureSize(uMap0, 0), at = ivec2(gl_FragCoord.xy);
    float rows = float(size.y), top = -99.0, own = -99.0, last = -99.0, mid = -99.0;
    int block = at.y / 16, from = block * 16;
    for (int b = 0; b < block; b++) top = max(top, texelFetch(uMap1, ivec2(at.x, b), 0).r);
    for (int j = max(from - 2, 0); j <= at.y; j++) {
        own = HORIZON + (texelFetch(uMap0, ivec2(at.x, j), 0).r - EYE) / zOf((float(j) + 0.5) / rows);
        if (j > from && mid >= own) top = max(top, crest(last, mid, own));
        top = max(top, own);
        last = mid;
        mid = own;
    }
    // The slope, over one patch of ground about as wide as the rows are deep: three columns of looks by three rows.
    float z = zOf(vUv.y);
    int l = max(at.x - 3, 0), r = min(at.x + 3, size.x - 1), n = max(at.y - 2, 0), f = min(at.y + 2, size.y - 1);
    vec3 a = vec3(texelFetch(uMap0, ivec2(l, n), 0).g, texelFetch(uMap0, ivec2(at.x, n), 0).g, texelFetch(uMap0, ivec2(r, n), 0).g);
    vec3 m = vec3(texelFetch(uMap0, ivec2(l, at.y), 0).g, 0.0, texelFetch(uMap0, ivec2(r, at.y), 0).g);
    vec3 c = vec3(texelFetch(uMap0, ivec2(l, f), 0).g, texelFetch(uMap0, ivec2(at.x, f), 0).g, texelFetch(uMap0, ivec2(r, f), 0).g);
    float zn = zOf((float(n) + 0.5) / rows), zf = zOf((float(f) + 0.5) / rows), step_ = float(r - l) * viewBox().z * 2.0 / float(size.x);
    float dx = (0.25 * (a.z - a.x) / zn + 0.5 * (m.z - m.x) / z + 0.25 * (c.z - c.x) / zf) / step_;
    // Away: straight on, not along the column, which fans out.
    float dz = dot(c - a, vec3(0.25, 0.5, 0.25)) / (zf - zn) - dx * vPos.x;
    o = vec4(top, own, dx, dz);
}
