// SNOW MOUNTAINS, map 2: what can be seen of map 1. Row by row, the highest the land has reached on the picture so far
// (so range.frag can find the land behind any pixel in a few looks), and the way the ground leans there.
//   r = the highest edge up to this row, g = this row's own edge, b and a = slope across and away
in vec2 vUv;
in vec2 vPos;
out vec4 o;
uniform sampler2D uMap0;

#define HORIZON  uP[1].x
#define EYE      uP[3].z

// How far off a row of the map is: 1.2 at the road to 70 at the last range, most of the rows spent on the mountains.
float zOf(float v) { return 1.2 * exp(4.066 * (1.0 - pow(max(1.0 - v, 0.0), 1.7))); }

void main() {
    ivec2 size = textureSize(uMap0, 0), at = ivec2(gl_FragCoord.xy);
    float rows = float(size.y), top = -99.0, own = -99.0;
    for (int j = 0; j <= at.y; j++) {
        own = HORIZON + (texelFetch(uMap0, ivec2(at.x, j), 0).r - EYE) / zOf((float(j) + 0.5) / rows);
        top = max(top, own);
    }
    float z = zOf(vUv.y);
    int l = max(at.x - 1, 0), r = min(at.x + 1, size.x - 1), n = max(at.y - 2, 0), f = min(at.y + 2, size.y - 1);
    float dx = (texelFetch(uMap0, ivec2(r, at.y), 0).g - texelFetch(uMap0, ivec2(l, at.y), 0).g)
             / (float(r - l) * viewBox().z * 2.0 / float(size.x) * z);
    // Away: straight on, not along the column, which fans out.
    float zn = zOf((float(n) + 0.5) / rows), zf = zOf((float(f) + 0.5) / rows);
    float dz = (texelFetch(uMap0, ivec2(at.x, f), 0).g - texelFetch(uMap0, ivec2(at.x, n), 0).g) / (zf - zn) - dx * vPos.x;
    o = vec4(top, own, dx, dz);
}
