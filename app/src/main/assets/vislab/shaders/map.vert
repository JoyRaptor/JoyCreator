// One big triangle over a type's map (types.json "maps"): vUv is the place in the map, vPos the place in the layer.
out vec2 vUv;
out vec2 vPos;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vec4 b = viewBox();
    vUv = p;
    vPos = b.xy + (p * 2.0 - 1.0) * b.zw;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
