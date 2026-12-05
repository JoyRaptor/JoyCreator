package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * {@link HeroClipRing} for a room that draws with a {@code GLSurfaceView} (Avatar Studio's stage): three calls from the
 * room's renderer and the lobby hero gets the last seconds of what the room showed, as a sharp clip (HERO-1).
 *
 * <ol>
 *   <li>The room's {@code EGLConfigChooser} asks for {@link #ATTRIB_RECORDABLE} (add the two ints to its list; a phone
 *       without such a config simply records nothing).</li>
 *   <li>At the end of {@code onDrawFrame} (before the view swaps): {@link #frame(int, int)}.</li>
 *   <li>When the person leaves (from the GL thread, e.g. {@code queueEvent}): {@link #takeTo(File)}, which also frees the
 *       encoder; or {@link #release()} to drop it.</li>
 * </ol>
 *
 * <p>GL-thread only. Costs one GPU copy a frame at the lobby card's size, at most 30 a second.</p>
 */
public final class HeroGlRecorder {

    /** Add to an EGL config attribute list (before {@code EGL_NONE}) so the room's surface can feed an encoder. */
    public static final int[] ATTRIB_RECORDABLE = {HeroClipRing.EGL_RECORDABLE_ANDROID, 1};

    private final int[] size;
    private final double seconds;
    @Nullable private HeroClipRing ring;
    @Nullable private EGLConfig config;
    private boolean off;

    /** @param seconds how much of the end the clip keeps (2-4) */
    public HeroGlRecorder(@NonNull Context c, double seconds) {
        this.size = HeroPrefs.clipSize(c);
        this.seconds = seconds;
    }

    /** GL thread, end of the room's frame ({@code w} x {@code h}, the surface's size), before it is shown. */
    public void frame(int w, int h) {
        if (off) return;
        EGLDisplay d = EGL14.eglGetCurrentDisplay();
        EGLContext ctx = EGL14.eglGetCurrentContext();
        EGLSurface win = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
        if (d == EGL14.EGL_NO_DISPLAY || ctx == EGL14.EGL_NO_CONTEXT || win == EGL14.EGL_NO_SURFACE) return;
        if (config == null) {
            config = recordableConfigOf(d, ctx);
            if (config == null) { off = true; return; }   // the room's config cannot feed an encoder
        }
        if (ring == null) ring = new HeroClipRing(size[0], size[1], HeroPrefs.FPS, seconds);
        ring.frame(d, config, ctx, win, w, h, System.nanoTime());
        if (ring.broken()) off = true;
    }

    /** GL thread: the room's picture paused for a while; the next frame follows on as a cut. */
    public void gap() {
        if (ring != null) ring.gap();
    }

    /**
     * GL thread: what was kept, written to {@code out} on a background thread (under a temporary name, put in place
     * whole), and the encoder freed. Nothing is written when there is not a second of picture.
     */
    public void takeTo(@NonNull File out) {
        HeroClipRing r = ring;
        ring = null;
        if (r == null) return;
        HeroClipRing.Snapshot snap = r.snapshot();
        r.release(EGL14.eglGetCurrentDisplay());
        if (snap == null) return;
        new Thread(() -> {
            File dir = out.getParentFile();
            if (dir != null) //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            File part = new File(out.getPath() + ".part");
            if (snap.writeTo(part)) HeroFiles.publish(part, out);
        }, "hero-clip-write").start();
    }

    /** GL thread: drop what was kept and free the encoder. */
    public void release() {
        HeroClipRing r = ring;
        ring = null;
        if (r != null) r.release(EGL14.eglGetCurrentDisplay());
    }

    /** The current context's own config, when it is recordable. */
    @Nullable
    private static EGLConfig recordableConfigOf(@NonNull EGLDisplay d, @NonNull EGLContext ctx) {
        int[] id = new int[1];
        if (!EGL14.eglQueryContext(d, ctx, EGL14.EGL_CONFIG_ID, id, 0)) return null;
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(d, new int[]{EGL14.EGL_CONFIG_ID, id[0], EGL14.EGL_NONE}, 0, cfg, 0, 1, n, 0)
                || n[0] == 0) return null;
        int[] rec = new int[1];
        if (!EGL14.eglGetConfigAttrib(d, cfg[0], HeroClipRing.EGL_RECORDABLE_ANDROID, rec, 0) || rec[0] == 0) return null;
        return cfg[0];
    }

    /** Where Avatar Studio's clip for a character goes: the app's own files, by the character's name. */
    @NonNull
    public static File avatarClip(@NonNull Context c, @NonNull String characterName) {
        return new File(new File(new File(c.getFilesDir(), "hero"), "avatar"),
                HeroStudio.safe(characterName) + com.fadcam.joyfolder.HeroClipName.SUFFIX);
    }
}
