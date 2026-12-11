#version 300 es
// jb_dim.frag — SEL-d "Dim the rest" (JB-5.20e D17 / G7): while a selection is up, everything on screen outside it fades
// toward the paper by u_alpha. Display only: drawn after the finished picture and before the lifted lines or paint, never
// into a layer, an export or a thumbnail, so no layer's alpha or blend mode is touched. Drawn tile by tile with
// jb_tile.vert over the visible document; blended (ONE, ONE_MINUS_SRC_ALPHA), so the screen becomes
// paper * a + picture * (1 - a). Inside the selection a = 0; a soft edge fades softly.
precision highp float;

uniform vec2 u_tileOrigin;
uniform float u_tileSize;
uniform float u_alpha;
uniform vec3 u_paper;          // the paper's colour (opaque)
uniform int u_hasKeep;         // 1 = u_keep holds the selection; 0 = dim everything (the lifted lines draw on top)
uniform sampler2D u_keep;      // R = the selection's coverage over its bounds, in the selection's own (unmoved) place
uniform mat3 u_docToKeep;      // document point -> u_keep's uv, through the inverse of the live drag

in vec2 v_uv;
out vec4 o_color;

void main() {
    vec2 doc = u_tileOrigin + v_uv * u_tileSize;
    float keep = 0.0;
    if (u_hasKeep == 1) {
        vec3 k = u_docToKeep * vec3(doc, 1.0);
        vec2 uv = k.xy / k.z;
        if (uv.x >= 0.0 && uv.y >= 0.0 && uv.x <= 1.0 && uv.y <= 1.0) keep = texture(u_keep, uv).r;
    }
    float a = u_alpha * (1.0 - keep);
    o_color = vec4(u_paper * a, a);
}
