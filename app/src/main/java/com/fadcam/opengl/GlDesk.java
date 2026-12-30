package com.fadcam.opengl;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.view.Surface;

import com.fadcam.FLog;

/** What a drawing thread needs of the phone before it can draw: a place to draw at, and windows (the film, a page) to draw into. */
final class GlDesk {
    private static final String TAG = "GlDesk";
    static final EGLSurface NONE = EGL14.EGL_NO_SURFACE;
    private static final int[] PLAIN = {EGL14.EGL_NONE};

    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLConfig config;

    /** Throws when the phone has no such thing to give. */
    void open() {
        EGLDisplay d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] n = new int[2];
        if (d == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(d, n, 0, n, 1)) throw trouble("no display");
        display = d;
        // Recordable: some makers' encoders take no other kind of picture.
        int[] want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE};
        EGLConfig[] found = new EGLConfig[1];
        if (!EGL14.eglChooseConfig(d, want, 0, found, 0, 1, n, 0) || n[0] < 1) throw trouble("no way to draw for an encoder");
        config = found[0];
        context = EGL14.eglCreateContext(d, config, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        if (context == EGL14.EGL_NO_CONTEXT) throw trouble("no context");
    }

    private static IllegalStateException trouble(String what) {
        return new IllegalStateException(what + " (0x" + Integer.toHexString(EGL14.eglGetError()) + ")");
    }

    boolean isOpen() {
        return context != EGL14.EGL_NO_CONTEXT;
    }

    /** A window to draw into, or {@link #NONE} when it cannot be had (just now). */
    EGLSurface window(Surface into) {
        if (!isOpen() || into == null || !into.isValid()) return NONE;
        try {
            EGLSurface w = EGL14.eglCreateWindowSurface(display, config, into, PLAIN, 0);
            if (w != null && w != NONE) return w;
            FLog.w(TAG, "no window (0x" + Integer.toHexString(EGL14.eglGetError()) + ")");
        } catch (RuntimeException e) {
            FLog.w(TAG, "no window: " + e.getMessage());
        }
        return NONE;
    }

    /** From here on this thread draws into that window. */
    boolean drawInto(EGLSurface window) {
        return isOpen() && window != NONE && EGL14.eglMakeCurrent(display, window, window, context);
    }

    /** The picture just drawn is done. False when the window is gone. */
    boolean handOver(EGLSurface window) {
        if (EGL14.eglSwapBuffers(display, window)) return true;
        int e = EGL14.eglGetError();
        FLog.w(TAG, "a picture was not taken (0x" + Integer.toHexString(e) + ")");
        return e != EGL14.EGL_BAD_SURFACE && e != EGL14.EGL_BAD_NATIVE_WINDOW;
    }

    void time(EGLSurface window, long ns) {
        EGLExt.eglPresentationTimeANDROID(display, window, ns);
    }

    /** {width, height} of a window now. */
    int[] size(EGLSurface window) {
        int[] s = new int[2];
        EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, s, 0);
        EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, s, 1);
        return s;
    }

    void shut(EGLSurface window) {
        if (window != NONE && display != EGL14.EGL_NO_DISPLAY) EGL14.eglDestroySurface(display, window);
    }

    boolean isThisThreads() {
        return isOpen() && context.equals(EGL14.eglGetCurrentContext());
    }

    /** This thread draws no more. One that ended with the context still its own freed it a second time, and took the app with it. */
    void stepAway() {
        if (display != EGL14.EGL_NO_DISPLAY) EGL14.eglMakeCurrent(display, NONE, NONE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglReleaseThread();
    }

    void close() {
        if (display == EGL14.EGL_NO_DISPLAY) return;
        if (isThisThreads()) EGL14.eglMakeCurrent(display, NONE, NONE, EGL14.EGL_NO_CONTEXT);
        if (isOpen()) EGL14.eglDestroyContext(display, context);
        EGL14.eglTerminate(display);
        context = EGL14.EGL_NO_CONTEXT;
        display = EGL14.EGL_NO_DISPLAY;
    }
}
