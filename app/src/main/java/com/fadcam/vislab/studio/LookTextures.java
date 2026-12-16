package com.fadcam.vislab.studio;

import android.opengl.GLES30;

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * One Studio item's look pictures as TEXTURES in Media3's share group (V2): two, used in turn, so
 * VisLab draws the next frame while the export may still be sampling the last one.
 *
 * <p>Nothing waits on the CPU. VisLab ends a frame with a fence the export waits on in the GPU
 * before sampling ({@link LookTexture#waitReady}); the export ends its sampling with a fence
 * ({@link LookTexture#sampled}) that VisLab waits on in the GPU before drawing into that texture
 * again ({@link #prepare}).</p>
 *
 * <p>Pictures are in GL's order (row 0 at the bottom), premultiplied, filtered NEAREST: Studio's
 * Canvas export drew the read-back Bitmap without filtering, so the GPU route samples the same
 * pixels.</p>
 */
final class LookTextures {

    private final int[] tex = new int[2];
    private final int[] fbo = new int[2];
    /** Per texture, the fence the export left after sampling it (0 = none). Set on Media3's thread. */
    final AtomicLongArray consumed = new AtomicLongArray(2);
    private int w, h, next;

    /** GL thread: the texture to draw the next frame into, sized and free of earlier sampling. */
    int prepare(int width, int height) {
        if (tex[0] == 0 || width != w || height != h) make(width, height);
        int slot = next;
        next = 1 - next;
        long f = consumed.getAndSet(slot, 0);
        if (f != 0) {
            GLES30.glWaitSync(f, 0, GLES30.GL_TIMEOUT_IGNORED);
            deleteSync(f);
        }
        return slot;
    }

    int fbo(int slot) {
        return fbo[slot];
    }

    int texture(int slot) {
        return tex[slot];
    }

    private void make(int width, int height) {
        release();
        GLES30.glGenTextures(2, tex, 0);
        GLES30.glGenFramebuffers(2, fbo, 0);
        for (int i = 0; i < 2; i++) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[i]);
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[i]);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, tex[i], 0);
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        w = width;
        h = height;
        next = 0;
    }

    /**
     * Deletes a fence, only on a thread with a current context: a delete on one with none crashes the emulator's
     * GL (12-16, "glDeleteSync error null ctx" as its last line). Skipped there, the fence is only a small leak.
     */
    static void deleteSync(long f) {
        if (f == 0) return;
        if (android.opengl.EGL14.eglGetCurrentContext() == android.opengl.EGL14.EGL_NO_CONTEXT) {
            android.util.Log.w("LookTextures", "a fence left undeleted: no GL context on " + Thread.currentThread().getName());
            return;
        }
        GLES30.glDeleteSync(f);
    }

    /** GL thread: lets go of both textures (the share group frees them once no draw uses them). */
    void release() {
        if (tex[0] != 0) {
            GLES30.glDeleteFramebuffers(2, fbo, 0);
            GLES30.glDeleteTextures(2, tex, 0);
            tex[0] = tex[1] = fbo[0] = fbo[1] = 0;
        }
        for (int i = 0; i < 2; i++) {
            long f = consumed.getAndSet(i, 0);
            deleteSync(f);
        }
    }
}
