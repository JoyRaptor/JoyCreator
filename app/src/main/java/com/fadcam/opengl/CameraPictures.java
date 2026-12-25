package com.fadcam.opengl;

import android.opengl.GLES11Ext;
import android.opengl.GLES20;

import java.nio.FloatBuffer;

/** Draws a camera's picture: over all there is, or small with an edge of its own; and a veil over what is not the film. */
final class CameraPictures {
    private static final String VERTEX = "uniform mat4 uLay;\nattribute vec4 aCorner;\nattribute vec4 aPlace;\n"
            + "varying vec2 vPicture;\nvarying vec2 vPlace;\nvoid main() {\n    gl_Position = aCorner;\n"
            + "    vPicture = (uLay * aPlace).xy;\n    vPlace = aPlace.xy;\n}\n";
    private static final String CAMERA = "#extension GL_OES_EGL_image_external : require\nprecision mediump float;\n"
            + "varying vec2 vPicture;\nvarying vec2 vPlace;\nuniform samplerExternalOES uCamera;\n";
    private static final String BIG = CAMERA + "uniform float uLight;\nvoid main() {\n"
            + "    vec4 c = texture2D(uCamera, vPicture);\n    gl_FragColor = vec4(c.rgb * uLight, c.a);\n}\n";
    /** uBox: the frame's sides, the short one 1. d: how far outside the rounded frame (below 0: inside it). */
    private static final String SMALL = CAMERA + "uniform vec2 uBox;\nuniform float uRound;\nuniform float uEdge;\n"
            + "void main() {\n    vec2 q = abs((vPlace - 0.5) * uBox) - uBox * 0.5 + vec2(uRound);\n"
            + "    float d = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - uRound;\n"
            + "    if (uRound > 0.0 && d > 0.0) discard;\n"
            + "    vec4 c = texture2D(uCamera, vPicture);\n    if (uEdge > 0.0 && d > -uEdge) c = vec4(1.0);\n"
            + "    gl_FragColor = c;\n}\n";
    private static final float ROUND = 0.08f, EDGE = 0.02f;

    private final int big, bigLay, bigLight, bigCorner, bigPlace;
    private final int small, smallLay, smallBox, smallRound, smallEdge, smallCorner, smallPlace;
    private final int veil, veilInk, veilCorner;

    CameraPictures() {
        big = GlBits.program(VERTEX, BIG);
        if (big == 0) throw new IllegalStateException("the camera's picture cannot be drawn");
        bigLay = GLES20.glGetUniformLocation(big, "uLay");
        bigLight = GLES20.glGetUniformLocation(big, "uLight");
        bigCorner = GLES20.glGetAttribLocation(big, "aCorner");
        bigPlace = GLES20.glGetAttribLocation(big, "aPlace");
        small = GlBits.program(VERTEX, SMALL);
        smallLay = GLES20.glGetUniformLocation(small, "uLay");
        smallBox = GLES20.glGetUniformLocation(small, "uBox");
        smallRound = GLES20.glGetUniformLocation(small, "uRound");
        smallEdge = GLES20.glGetUniformLocation(small, "uEdge");
        smallCorner = GLES20.glGetAttribLocation(small, "aCorner");
        smallPlace = GLES20.glGetAttribLocation(small, "aPlace");
        veil = GlBits.program("attribute vec4 aCorner;\nvoid main() {\n    gl_Position = aCorner;\n}\n",
                "precision mediump float;\nuniform vec4 uInk;\nvoid main() {\n    gl_FragColor = uInk;\n}\n");
        veilInk = GLES20.glGetUniformLocation(veil, "uInk");
        veilCorner = GLES20.glGetAttribLocation(veil, "aCorner");
    }

    private static void use(int program, int texture, int layAt, float[] lay) {
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);     // where a sampler looks unless told otherwise
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES20.glUniformMatrix4fv(layAt, 1, false, lay, 0);
    }

    /**
     * @param lay   from a place in the film to the place in the camera's texture seen there
     * @param light 1 as it is, 2 twice as bright
     */
    void big(int texture, float[] lay, float light) {
        use(big, texture, bigLay, lay);
        GLES20.glUniform1f(bigLight, light);
        GlBits.quad(bigCorner, GlBits.WHOLE, bigPlace, GlBits.PLACES);
    }

    /** @param shape the frame's width over its height */
    void small(int texture, float[] lay, FloatBuffer corners, float shape, boolean rounded, boolean edged) {
        if (small == 0) return;
        use(small, texture, smallLay, lay);
        GLES20.glUniform2f(smallBox, Math.max(1f, shape), Math.max(1f, 1f / shape));
        GLES20.glUniform1f(smallRound, rounded ? ROUND : 0f);
        GLES20.glUniform1f(smallEdge, edged ? EDGE : 0f);
        GlBits.quad(smallCorner, corners, smallPlace, GlBits.PLACES);
    }

    void veil(float dark) {
        if (veil == 0) return;
        GlBits.blend(true);
        GLES20.glUseProgram(veil);
        GLES20.glUniform4f(veilInk, 0f, 0f, 0f, dark);
        GlBits.quad(veilCorner, GlBits.WHOLE, 0, null);
        GlBits.blend(false);
    }
}
