package com.fadcam.opengl;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import java.nio.FloatBuffer;

/** A bitmap laid over the film: the stamp, the boxes round what was found, the sound's picture. */
final class LaidOver {

    /** How a bitmap is laid on; one for all of them. */
    static final class Paste {
        final int program, corner, place, sheet;

        Paste() {
            program = GlBits.program("attribute vec4 aCorner;\nattribute vec2 aPlace;\nvarying vec2 vPlace;\n"
                            + "void main() {\n    gl_Position = aCorner;\n    vPlace = aPlace;\n}\n",
                    "precision mediump float;\nvarying vec2 vPlace;\nuniform sampler2D uSheet;\nvoid main() {\n"
                            + "    vec4 c = texture2D(uSheet, vPlace);\n    if (c.a < 0.01) discard;\n    gl_FragColor = c;\n}\n");
            corner = GLES20.glGetAttribLocation(program, "aCorner");
            place = GLES20.glGetAttribLocation(program, "aPlace");
            sheet = GLES20.glGetUniformLocation(program, "uSheet");
        }
    }

    private final Paste paste;
    private final int texture;
    private int w, h;

    LaidOver(Paste paste) {
        this.paste = paste;
        texture = GlBits.texture(GLES20.GL_TEXTURE_2D);
    }

    /** What it shows from now on. The same size again costs the phone no new room. */
    void picture(Bitmap b) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        if (b.getWidth() == w && b.getHeight() == h) {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, b);
            return;
        }
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        w = b.getWidth();
        h = b.getHeight();
    }

    /** @param corners lower left, lower right, upper left, upper right */
    void draw(FloatBuffer corners) {
        if (w == 0 || paste.program == 0) return;
        GlBits.blend(true);
        GLES20.glUseProgram(paste.program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(paste.sheet, 0);
        GlBits.quad(paste.corner, corners, paste.place, GlBits.TOP_FIRST);
        GlBits.blend(false);
    }
}
