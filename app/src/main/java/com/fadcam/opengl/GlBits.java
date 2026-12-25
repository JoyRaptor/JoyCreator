package com.fadcam.opengl;

import android.opengl.GLES20;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** The few things all the painter's drawing shares. */
final class GlBits {
    /** The corners of all there is to draw on: lower left, lower right, upper left, upper right. */
    static final FloatBuffer WHOLE = floats(-1, -1, 1, -1, -1, 1, 1, 1);
    /** The same corners in a camera's picture, 0..1. */
    static final FloatBuffer PLACES = floats(0, 0, 1, 0, 0, 1, 1, 1);
    /** And in a bitmap, whose first row is its top. */
    static final FloatBuffer TOP_FIRST = floats(0, 1, 1, 1, 0, 0, 1, 0);

    private GlBits() {}

    static FloatBuffer floats(float... f) {
        FloatBuffer b = ByteBuffer.allocateDirect(f.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(f).position(0);
        return b;
    }

    /** 0 when the phone will not have it; what it said is in the log. */
    static int program(String vertex, String fragment) {
        int p = GLES20.glCreateProgram();
        int[] ok = new int[1];
        for (int kind : new int[]{GLES20.GL_VERTEX_SHADER, GLES20.GL_FRAGMENT_SHADER}) {
            int s = GLES20.glCreateShader(kind);
            GLES20.glShaderSource(s, kind == GLES20.GL_VERTEX_SHADER ? vertex : fragment);
            GLES20.glCompileShader(s);
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
            if (ok[0] == 0) FLog.e("GlBits", "a shader does not compile: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glAttachShader(p, s);
            GLES20.glDeleteShader(s);
        }
        GLES20.glLinkProgram(p);
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] != 0) return p;
        FLog.e("GlBits", "a program does not link: " + GLES20.glGetProgramInfoLog(p));
        GLES20.glDeleteProgram(p);
        return 0;
    }

    /** A new texture, left bound. */
    static int texture(int kind) {
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(kind, id[0]);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return id[0];
    }

    /** One four-cornered shape with the program in use. {@code places} is null for a plain colour. */
    static void quad(int at, FloatBuffer corners, int placeAt, FloatBuffer places) {
        GLES20.glEnableVertexAttribArray(at);
        GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 0, corners);
        if (places != null) {
            GLES20.glEnableVertexAttribArray(placeAt);
            GLES20.glVertexAttribPointer(placeAt, 2, GLES20.GL_FLOAT, false, 0, places);
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(at);
        if (places != null) GLES20.glDisableVertexAttribArray(placeAt);
    }

    static void blend(boolean on) {
        if (!on) {
            GLES20.glDisable(GLES20.GL_BLEND);
            return;
        }
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }
}
