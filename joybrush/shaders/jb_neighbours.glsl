// jb_neighbours.glsl - a tile's 3x3 neighbourhood as nine samplers (EVD-h liquify). Sampler arrays cannot be indexed by a
// computed value in ES 3.0, so the cell is chosen by branches, as jb_smudge_dab.frag's pickup does. u_n11 is the tile
// itself; a cell with no tile is bound to a transparent (zero) texture. Explicit LOD: no derivatives across branches.
uniform vec2 u_tileOrigin;
uniform float u_tileSize;
uniform sampler2D u_n00;
uniform sampler2D u_n10;
uniform sampler2D u_n20;
uniform sampler2D u_n01;
uniform sampler2D u_n11;
uniform sampler2D u_n21;
uniform sampler2D u_n02;
uniform sampler2D u_n12;
uniform sampler2D u_n22;

vec4 jb_neighbour(vec2 docPx) {
    vec2 q = (docPx - u_tileOrigin) / u_tileSize;
    ivec2 cell = clamp(ivec2(floor(q)) + ivec2(1), ivec2(0), ivec2(2));
    vec2 uv = clamp(q - vec2(cell - ivec2(1)), 0.0, 1.0);
    if (cell.y == 0) {
        if (cell.x == 0) return textureLod(u_n00, uv, 0.0);
        if (cell.x == 1) return textureLod(u_n10, uv, 0.0);
        return textureLod(u_n20, uv, 0.0);
    }
    if (cell.y == 1) {
        if (cell.x == 0) return textureLod(u_n01, uv, 0.0);
        if (cell.x == 1) return textureLod(u_n11, uv, 0.0);
        return textureLod(u_n21, uv, 0.0);
    }
    if (cell.x == 0) return textureLod(u_n02, uv, 0.0);
    if (cell.x == 1) return textureLod(u_n12, uv, 0.0);
    return textureLod(u_n22, uv, 0.0);
}
