#version 300 es
// jb_lift_mesh.vert — one tile of lifted paint drawn through Select's Bend net (EVD-g): each mesh point carries where it
// lands in the document and where it sits in the tile, so a triangle samples the tile through its own affine map, exactly
// as the CPU commit (Resample.warpMesh) fills it.
precision highp float;

layout(location = 0) in vec2 a_doc;   // document px, where the point landed
layout(location = 1) in vec2 a_uv;    // 0..1 in the tile

uniform mat3 u_docToClip;

out vec2 v_uv;

void main() {
    vec3 c = u_docToClip * vec3(a_doc, 1.0);
    gl_Position = vec4(c.xy, 0.0, c.z);
    v_uv = a_uv;
}
