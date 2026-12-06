package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * A hero clip for a room whose window cannot be copied (Avatar Studio's stage: 4x multisampled, OpenGL ES 2), HERO-1.
 * The window's look is left exactly as it is. Only while a clip frame is due (at most {@link HeroPrefs#FPS} a second,
 * never every display frame) the room draws its picture once more into a plain texture the size of its own surface;
 * then, in a small context of its own that shares that texture, the recorder lays the card-shaped part of it into the
 * encoder at the card's size (four smoothed samples a pixel, so edges stay soft without the window's multisampling).
 *
 * <p>The card shows the stage's whole height, centred; a stage narrower than the card gets its own dark colour at the
 * sides. GL thread only. Any failure turns recording off quietly: the room never notices and the lobby keeps its
 * still.</p>
 */
public final class HeroStageRecorder {

    private static final String TAG = "HeroClip";

    /** The room draws its picture into framebuffer {@code fb} ({@code w} x {@code h}, its own surface's size). */
    public interface Draw {
        void into(int fb, int w, int h);
    }

    private final int cw, ch;
    private final double seconds;
    /** The stage's own dark (the pilot's #0d0d10), where the card is wider than the stage. */
    private static final float[] EDGE = {0.051f, 0.051f, 0.063f};

    @Nullable private HeroClipRing ring;
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    @Nullable private EGLConfig recCfg;
    private EGLContext recCtx = EGL14.EGL_NO_CONTEXT;
    // in the room's context (shared with ours)
    private int tex, fbo, texW, texH;
    // in our context
    private int prog, aPos, uTex, uRange, uStep, uEdge;
    private boolean off;

    private static final FloatBuffer QUAD = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});

    private static final String VS = "attribute vec2 aPos; varying vec2 vUv; uniform vec4 uRange;\n"
            + "void main(){ vec2 t = aPos * 0.5 + 0.5; vUv = vec2(mix(uRange.x, uRange.z, t.x), mix(uRange.y, uRange.w, t.y));\n"
            + " gl_Position = vec4(aPos, 0.0, 1.0); }\n";
    private static final String FS = "precision mediump float; varying vec2 vUv; uniform sampler2D uTex;\n"
            + "uniform vec2 uStep; uniform vec3 uEdge;\n"
            + "void main(){ if (vUv.x < 0.0 || vUv.x > 1.0) { gl_FragColor = vec4(uEdge, 1.0); return; }\n"
            + " vec4 c = texture2D(uTex, vUv + vec2(-uStep.x, -uStep.y)) + texture2D(uTex, vUv + vec2(uStep.x, -uStep.y))\n"
            + "        + texture2D(uTex, vUv + vec2(-uStep.x, uStep.y)) + texture2D(uTex, vUv + vec2(uStep.x, uStep.y));\n"
            + " gl_FragColor = vec4(c.rgb * 0.25, 1.0); }\n";

    /** @param seconds how much of the end the clip keeps (2-4) */
    public HeroStageRecorder(@NonNull Context c, double seconds) {
        int[] s = HeroPrefs.clipSize(c);
        this.cw = s[0];
        this.ch = s[1];
        this.seconds = seconds;
    }

    /**
     * GL thread, the room's context current, after its frame is drawn (before the swap): when a clip frame is due,
     * {@code draw} paints the picture once more, and it goes into the clip. {@code w} x {@code h} is the room's surface.
     */
    /** EXPERIMENT (lane N, never landed): 0 = as built, 1 = card resolution, 2 = card resolution at 15 a second. */
    public int expMode;
    private long expLast;

    public void frame(int w0, int h0, @NonNull Draw draw0) {
        if (off || w0 <= 0 || h0 <= 0) return;
        long now = System.nanoTime();
        if (ring != null && !ring.due(now)) return;
        if (expMode == 2 && now - expLast < 60_000_000L) return;
        expLast = now;
        float k = expMode >= 1 ? Math.min(1f, ch / (float) h0) : 1f;
        final int w = Math.max(2, Math.round(w0 * k)), h = Math.max(2, Math.round(h0 * k));
        final Draw draw = expMode >= 1 ? (fb, dw, dh) -> draw0.into(fb, -w, -h) : draw0;   // negative size: the room scales its view
        EGLDisplay d = EGL14.eglGetCurrentDisplay();
        EGLContext room = EGL14.eglGetCurrentContext();
        EGLSurface draws = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
        EGLSurface reads = EGL14.eglGetCurrentSurface(EGL14.EGL_READ);
        if (d == EGL14.EGL_NO_DISPLAY || room == EGL14.EGL_NO_CONTEXT || draws == EGL14.EGL_NO_SURFACE) return;
        try {
            if (recCtx == EGL14.EGL_NO_CONTEXT && !begin(d, room)) { off = true; return; }
            if (!target(w, h)) { off = true; return; }
            draw.into(fbo, w, h);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glViewport(0, 0, w0, h0);
            GLES20.glFlush();                                   // the texture is finished before our context reads it
            if (ring == null) ring = new HeroClipRing(cw, ch, HeroPrefs.FPS, seconds);
            ring.frameDrawn(d, recCfg, recCtx, () -> lay(w, h), now);
            if (ring.broken()) off = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "the stage clip stopped", e);
            off = true;
        } finally {
            EGL14.eglMakeCurrent(d, draws, reads, room);
        }
        if (off) drop();
    }

    /** A plain RGBA config whose surfaces an encoder can take, and our small context sharing the room's objects. */
    private boolean begin(@NonNull EGLDisplay d, @NonNull EGLContext room) {
        int[] attrs = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, HeroClipRing.EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE};
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(d, attrs, 0, cfg, 0, 1, n, 0) || n[0] == 0) return false;
        EGLContext c = EGL14.eglCreateContext(d, cfg[0], room,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        if (c == null || c == EGL14.EGL_NO_CONTEXT) return false;
        display = d;
        recCfg = cfg[0];
        recCtx = c;
        return true;
    }

    /** The room's picture goes into a plain texture of its own surface's size (made again if the size changes). */
    private boolean target(int w, int h) {
        if (fbo != 0 && texW == w && texH == h) return true;
        freeTarget();
        int[] t = new int[1], f = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
        boolean ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        tex = t[0];
        fbo = f[0];
        texW = w;
        texH = h;
        if (!ok) freeTarget();
        return ok;
    }

    /** Our context, the encoder's surface current: the card-shaped middle of the picture, at the card's size. */
    private void lay(int w, int h) {
        if (prog == 0) {
            prog = program();
            aPos = GLES20.glGetAttribLocation(prog, "aPos");
            uTex = GLES20.glGetUniformLocation(prog, "uTex");
            uRange = GLES20.glGetUniformLocation(prog, "uRange");
            uStep = GLES20.glGetUniformLocation(prog, "uStep");
            uEdge = GLES20.glGetUniformLocation(prog, "uEdge");
        }
        // the stage's whole height; as wide as the card's shape asks, centred
        float span = (h * (cw / (float) ch)) / w;
        float u0 = 0.5f - span / 2, u1 = 0.5f + span / 2;
        // a quarter of a card pixel each way, in the texture: four samples cover the pixels one card pixel stands for
        float sx = span / cw / 4f * 1.5f, sy = 1f / ch / 4f * 1.5f;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, cw, ch);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        GLES20.glUseProgram(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glUniform4f(uRange, u0, 0f, u1, 1f);
        GLES20.glUniform2f(uStep, sx, sy);
        GLES20.glUniform3f(uEdge, EDGE[0], EDGE[1], EDGE[2]);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        QUAD.position(0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, QUAD);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }

    private static int program() {
        int vs = shader(GLES20.GL_VERTEX_SHADER, VS), fs = shader(GLES20.GL_FRAGMENT_SHADER, FS);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        if (ok[0] == 0) throw new IllegalStateException("hero clip program: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("hero clip shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    /**
     * GL thread, the room's context still current (call it before the view pauses): what was kept goes to {@code out}
     * on a background thread (under a temporary name, put in place whole), and everything is freed. Nothing is written
     * when there is not a second of picture.
     */
    public void takeTo(@NonNull File out) {
        HeroClipRing r = ring;
        HeroClipRing.Snapshot snap = r == null ? null : r.snapshot();
        release();
        if (snap == null) return;
        new Thread(() -> {
            File dir = out.getParentFile();
            if (dir != null) //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            File part = new File(out.getPath() + ".part");
            if (snap.writeTo(part)) HeroFiles.publish(part, out);
        }, "hero-clip-write").start();
    }

    /** GL thread, the room's context current: drop what was kept and free everything (recording can start again). */
    public void release() {
        freeTarget();
        drop();
        off = false;
    }

    /**
     * The room's context is gone (its surface was made again): forget the texture without touching GL (it went with
     * the context), and free the encoder and our own context.
     */
    public void lost() {
        tex = fbo = texW = texH = 0;
        drop();
        off = false;
    }

    private void freeTarget() {
        if (fbo != 0) GLES20.glDeleteFramebuffers(1, new int[]{fbo}, 0);
        if (tex != 0) GLES20.glDeleteTextures(1, new int[]{tex}, 0);
        tex = fbo = texW = texH = 0;
    }

    /** The encoder, its surface and our context go (EGL only; whatever context is current stays current). */
    private void drop() {
        HeroClipRing r = ring;
        ring = null;
        if (display == EGL14.EGL_NO_DISPLAY) return;
        if (r != null) r.release(display);
        if (recCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, recCtx);
        recCtx = EGL14.EGL_NO_CONTEXT;
        recCfg = null;
        prog = 0;
        display = EGL14.EGL_NO_DISPLAY;
    }

    /**
     * Where Avatar Studio's clip for a character goes: the app's own files, by the character's name (read the same way
     * as its file's readable name, so the lobby's card and the room agree).
     */
    @NonNull
    public static File avatarClip(@NonNull Context c, @NonNull String characterName) {
        return new File(new File(new File(c.getFilesDir(), "hero"), "avatar"),
                HeroStudio.safe(com.fadcam.joyfolder.ReadableNames.sanitize(characterName))
                        + com.fadcam.joyfolder.HeroClipName.SUFFIX);
    }
}
