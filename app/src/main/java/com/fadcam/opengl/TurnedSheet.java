package com.fadcam.opengl;

import android.opengl.GLES20;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The live picture drawn on a sheet of its own and laid on the screen turned, for a phone held on its side while the
 * screen stays upright: the person sees their level film level. GL thread only; costs one extra pass, only when turned.
 */
final class TurnedSheet {
    private static final String TAG = "TurnedSheet";
    private static final String VERTEX = "attribute vec4 aPosition;\nattribute vec2 aPlace;\nvarying vec2 vPlace;\n"
            + "void main() {\n    gl_Position = aPosition;\n    vPlace = aPlace;\n}\n";
    private static final String FRAGMENT = "precision mediump float;\nvarying vec2 vPlace;\nuniform sampler2D uSheet;\n"
            + "void main() {\n    gl_FragColor = vec4(texture2D(uSheet, vPlace).rgb, 1.0);\n}\n";
    private static final FloatBuffer CORNERS = buffer(-1, -1, 1, -1, -1, 1, 1, 1);

    private int frame, sheet, program, width, height, laid = -1;
    private FloatBuffer place;

    private static FloatBuffer buffer(float... f) {
        FloatBuffer b = ByteBuffer.allocateDirect(f.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(f).position(0);
        return b;
    }

    /** What is drawn from here on goes to a sheet of w by h; false when this phone cannot (then draw straight). */
    boolean begin(int w, int h) {
        int[] id = new int[1];
        if (frame == 0 || width != w || height != h) {
            release();
            GLES20.glGenTextures(1, id, 0);
            sheet = id[0];
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sheet);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
            GLES20.glGenFramebuffers(1, id, 0);
            frame = id[0];
            width = w;
            height = h;
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, sheet, 0);
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                FLog.w(TAG, "no sheet of " + w + "x" + h);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                release();
                return false;
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame);
        return true;
    }

    /** Lays the sheet over the whole screen surface, turned clockwise by 90, 180 or 270. */
    void lay(int screenW, int screenH, int turn) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (program == 0) program = program();
        if (laid != turn) {
            laid = turn;
            place = turn == 90 ? buffer(1, 0, 1, 1, 0, 0, 0, 1)
                    : turn == 270 ? buffer(0, 1, 0, 0, 1, 1, 1, 0) : buffer(1, 1, 0, 1, 1, 0, 0, 0);
        }
        GLES20.glViewport(0, 0, screenW, screenH);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sheet);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uSheet"), 0);
        int at = GLES20.glGetAttribLocation(program, "aPosition"), uv = GLES20.glGetAttribLocation(program, "aPlace");
        GLES20.glEnableVertexAttribArray(at);
        GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 0, CORNERS);
        GLES20.glEnableVertexAttribArray(uv);
        GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 0, place);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(at);
        GLES20.glDisableVertexAttribArray(uv);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        GLES20.glUseProgram(0);
    }

    private static int program() {
        int p = GLES20.glCreateProgram();
        for (int kind : new int[]{GLES20.GL_VERTEX_SHADER, GLES20.GL_FRAGMENT_SHADER}) {
            int s = GLES20.glCreateShader(kind);
            GLES20.glShaderSource(s, kind == GLES20.GL_VERTEX_SHADER ? VERTEX : FRAGMENT);
            GLES20.glCompileShader(s);
            GLES20.glAttachShader(p, s);
            GLES20.glDeleteShader(s);
        }
        GLES20.glLinkProgram(p);
        return p;
    }

    void release() {
        if (frame != 0) GLES20.glDeleteFramebuffers(1, new int[]{frame}, 0);
        if (sheet != 0) GLES20.glDeleteTextures(1, new int[]{sheet}, 0);
        frame = sheet = 0;
    }
}
