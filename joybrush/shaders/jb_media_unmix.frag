#version 300 es
// jb_media_unmix.frag — K26: a pencil or oil stroke's paint ALONE, out of the layer's look tile and its ground tile.
// GPU twin of MediaGround.unmix (core/media/MediaGround.kt): the least coverage D, premultiplied, with D over ground = look.
// The look is exactly what jb_media_render.frag (u_look = 1) laid over the ground, so D is what it handed over (u_look = 2).
// Blending is OFF: D replaces the target. Both tiles are premultiplied RGBA8, the target's own size: texel = pixel.
precision highp float;

uniform sampler2D u_look;
uniform sampler2D u_ground;
// The same paint over the bare paper (jb_media_render.frag u_look = 3) and the paper colour, when u_hasPaper is 1: where the
// ground is opaque, the paint keeps its own coverage, not only the least that reproduces the pixel (MediaGround.unmixHiding).
uniform sampler2D u_onPaper;
uniform vec3 u_paper;
uniform float u_hasPaper;

in vec2 v_uv;
out vec4 o_color;

const float SLACK = 0.5 / 255.0;   // MediaGround.UNMIX_SLACK: half a byte of RGBA8 rounding
const float HIDE_GROUND_A = 254.5 / 255.0;   // MediaGround.HIDE_GROUND_A
const float HIDE_CONTRAST = 0.1;             // MediaGround.HIDE_CONTRAST

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    vec4 l = texelFetch(u_look, c, 0);
    vec4 g = texelFetch(u_ground, c, 0);
    if (l == g) { o_color = vec4(0.0); return; }
    float a = g.a < 1.0 ? (l.a - g.a) / (1.0 - g.a) : 0.0;
    for (int i = 0; i < 3; i++) {
        if (g[i] > 0.0) a = max(a, 1.0 - (l[i] + SLACK) / g[i]);
        if (g[i] < 1.0) a = max(a, (l[i] - SLACK - g[i]) / (1.0 - g[i]));
    }
    a = clamp(a, 0.0, 1.0);
    if (u_hasPaper > 0.5 && g.a >= HIDE_GROUND_A) {
        vec4 p = texelFetch(u_onPaper, c, 0);
        vec3 fp = p.rgb + u_paper * (1.0 - p.a);
        float t = -1.0;
        for (int i = 0; i < 3; i++) {
            float du = u_paper[i] - g[i];
            if (abs(du) >= HIDE_CONTRAST) t = max(t, clamp((fp[i] - l[i]) / du, 0.0, 1.0));
        }
        if (t >= 0.0) a = max(a, 1.0 - t);
    }
    o_color = vec4(clamp(l.rgb - g.rgb * (1.0 - a), vec3(0.0), vec3(a)), a);
}
