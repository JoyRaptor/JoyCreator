#version 100

// STU-7 video trails: one weighted sum of up to eight frames, in linear light (FootageTrailRings).
// Unused inputs are bound to uTex0 with weight 0, so there are no branches.
precision highp float;
precision highp sampler2D;
varying highp vec2 vUv;
uniform sampler2D uTex0;
uniform sampler2D uTex1;
uniform sampler2D uTex2;
uniform sampler2D uTex3;
uniform sampler2D uTex4;
uniform sampler2D uTex5;
uniform sampler2D uTex6;
uniform sampler2D uTex7;
uniform vec4 uW0, uW1;

// As high-gather.frag: premultiplied colour to linear light and back.
vec4 toLinear(vec4 color) {
    vec3 straight = clamp(color.rgb / max(color.a, 1.0 / 255.0), 0.0, 1.0);
    return vec4(color.a * mix(straight / 12.92,
            pow((straight + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), straight)), color.a);
}

vec4 toCoded(vec4 color) {
    vec3 straight = clamp(color.rgb / max(color.a, 0.000001), 0.0, 1.0);
    return vec4(color.a * mix(12.92 * straight,
            1.055 * pow(straight, vec3(1.0 / 2.4)) - 0.055,
            step(vec3(0.0031308), straight)), color.a);
}

void main() {
    vec4 sum = uW0.x * toLinear(texture2D(uTex0, vUv))
            + uW0.y * toLinear(texture2D(uTex1, vUv))
            + uW0.z * toLinear(texture2D(uTex2, vUv))
            + uW0.w * toLinear(texture2D(uTex3, vUv))
            + uW1.x * toLinear(texture2D(uTex4, vUv))
            + uW1.y * toLinear(texture2D(uTex5, vUv))
            + uW1.z * toLinear(texture2D(uTex6, vUv))
            + uW1.w * toLinear(texture2D(uTex7, vUv));
    gl_FragColor = toCoded(sum);
}
