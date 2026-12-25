package android.opengl;

import java.nio.Buffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Host-test stand-in for the GPU (cloud job 01, 2026-12-03): just enough of GLES 3.0 for {@code GlPaintEngine}'s tile and
 * media bookkeeping to run on the JVM. It draws nothing. What it keeps is texture NAMES the way a driver does: a deleted
 * name is no texture any more ({@link #glIsTexture}), and generating reuses the lowest free name, as drivers do, so a
 * texture let go while still in use comes back as somebody else's tile, as on the phone. Android's own class wins on a
 * device; android.jar is compile-only here, so this is the one the tests load.
 */
public class GLES30 {
    private static int nextName = 1;
    private static final java.util.TreeSet<Integer> freed = new java.util.TreeSet<>();
    /** Freed names in the order they were freed, for {@link #reuseOldestFreedFirst}. */
    private static final java.util.LinkedHashSet<Integer> freedOrder = new java.util.LinkedHashSet<>();
    /**
     * Some drivers hand back the name freed LONGEST ago instead of the lowest one (a free-list queue). Either way a name
     * still listed by an owner must never come back; the order only decides which stale name a bug meets first.
     */
    public static boolean reuseOldestFreedFirst = false;
    /**
     * The Note 9's driver hands back the name freed MOST RECENTLY first (a free-list stack; TextureNameReuseProbe measured
     * it): a name deleted while still listed comes straight back from the very next glGen.
     */
    public static boolean reuseNewestFreedFirst = false;
    private static final Set<Integer> alive = new HashSet<>();
    private static final Map<Integer, Integer> attached = new HashMap<>();

    /** One in this many new framebuffer checks says incomplete, as a phone short of graphics memory does (0 = never). */
    public static int failOneIn = 0;
    private static java.util.Random failures = new java.util.Random(1);

    /**
     * The n-th texture given storage from now ({@link #glTexImage2D}; 1 = the next) gets none behind it, as on a phone short
     * of graphics memory: storage is only promised when a texture is made, so no error is raised, and a framebuffer it is
     * attached to says incomplete at first use (0 = never). Counts down; set it again for another.
     */
    public static int refuseStorageAt = 0;
    private static final Set<Integer> storageless = new HashSet<>();
    private static int boundTexture = 0;

    /**
     * The n-th texture given storage from now ({@link #glTexImage2D}; 1 = the next) is refused with GL_OUT_OF_MEMORY, as a
     * driver that checks at once does: the error waits for {@link #glGetError} and the texture has no storage (0 = never).
     */
    public static int outOfMemoryAt = 0;
    /**
     * The n-th framebuffer blit from now ({@link #glBlitFramebuffer}; 1 = the next) copies nothing and raises
     * GL_INVALID_FRAMEBUFFER_OPERATION, as an incomplete source or target does (0 = never).
     */
    public static int failBlitAt = 0;
    /** The n-th upload of pixels from now ({@link #glTexSubImage2D}; 1 = the next) finds no memory behind the promise (0 = never). */
    public static int outOfMemoryAtUpload = 0;
    /** The error a call left, until {@link #glGetError} reads it (GL keeps it the same way). */
    private static int pendingError = 0;
    /** Every blit that copied, in order: {source texture, target texture} (what was attached to the read and draw framebuffers). */
    public static final java.util.List<int[]> blits = new java.util.ArrayList<>();

    /**
     * DRG-e GPU fault (Note 9 queue 344, 12-11): every GL use of a texture NAME that is no texture any more, in the order met:
     * "bind dead T", "attach dead T", "draw into dead T". On a phone such a draw renders to or samples memory the driver has
     * let go, which an Adreno can fault on. Read by tests; [reset] clears it. A draw whose target is also bound on a texture
     * unit goes to [feedbacks] ("feedback T on unit U"): the stand-in cannot tell whether the program samples that unit.
     */
    public static final java.util.List<String> deadUses = new java.util.ArrayList<>();
    public static final java.util.List<String> feedbacks = new java.util.ArrayList<>();
    /** The texture on each unit (GL_TEXTURE0 = 0), the active unit, the framebuffers bound for drawing and reading. */
    private static final Map<Integer, Integer> unitTextures = new HashMap<>();
    private static int activeUnit = 0, drawFramebuffer = 0, readFramebuffer = 0;
    /** What each framebuffer object has on its colour attachment 0 (GL keeps it per object, not per binding point). */
    private static final Map<Integer, Integer> framebufferTextures = new HashMap<>();
    private static int nextFramebuffer = 100000;

    /**
     * DRG-e GPU load (Note 9 queue 345, 12-11): while {@link #recordSubmits} is on, every instanced draw (its target texture,
     * instance count and the floats last uploaded to the array buffer) and every glFlush/glFinish, in order, so a test can
     * see how much drawing goes to the GPU between flushes. Off by default (it copies every upload).
     */
    public static boolean recordSubmits = false;
    public static final class Draw {
        public final int target, instances; public final float[] data;
        Draw(int target, int instances, float[] data) { this.target = target; this.instances = instances; this.data = data; }
    }
    /** {@link Draw}s and the string "flush", in the order GL met them. */
    public static final java.util.List<Object> submits = new java.util.ArrayList<>();
    private static float[] arrayData = new float[0];

    /** Forget every name (call at the start of a test). */
    public static synchronized void reset() { nextName = 1; freed.clear(); freedOrder.clear(); reuseOldestFreedFirst = false; reuseNewestFreedFirst = false; alive.clear(); attached.clear(); failOneIn = 0; failures = new java.util.Random(1); refuseStorageAt = 0; storageless.clear(); boundTexture = 0; outOfMemoryAt = 0; outOfMemoryAtUpload = 0; failBlitAt = 0; pendingError = 0; blits.clear(); deadUses.clear(); feedbacks.clear(); unitTextures.clear(); activeUnit = 0; drawFramebuffer = 0; readFramebuffer = 0; framebufferTextures.clear(); nextFramebuffer = 100000; recordSubmits = false; submits.clear(); arrayData = new float[0]; }

    /** A draw: its target must be a texture still, and no unit may sample that same texture. */
    private static synchronized void checkDraw() {
        Integer target = framebufferTextures.get(drawFramebuffer);
        if (target == null || target == 0) return;
        if (!alive.contains(target)) deadUses.add("draw into dead " + target);
        for (Map.Entry<Integer, Integer> u : unitTextures.entrySet())
            if (u.getValue().intValue() == target) feedbacks.add("feedback " + target + " on unit " + u.getKey());
    }
    public static synchronized Set<Integer> liveTextures() { return new HashSet<>(alive); }
    /** Whether [t] is a texture with memory behind it (see {@link #refuseStorageAt}). */
    public static synchronized boolean hasStorage(int t) { return alive.contains(t) && !storageless.contains(t); }

    private static synchronized void gen(int n, int[] out, int offset) {
        for (int i = 0; i < n; i++) {
            Integer reuse;
            if (reuseNewestFreedFirst) {
                reuse = null;
                for (Integer x : freedOrder) reuse = x;
                if (reuse != null) { freedOrder.remove(reuse); freed.remove(reuse); }
            } else if (reuseOldestFreedFirst) {
                java.util.Iterator<Integer> it = freedOrder.iterator();
                reuse = it.hasNext() ? it.next() : null;
                if (reuse != null) { it.remove(); freed.remove(reuse); }
            } else {
                reuse = freed.pollFirst();
                if (reuse != null) freedOrder.remove(reuse);
            }
            out[offset + i] = reuse != null ? reuse : nextName++;
        }
    }
    public static synchronized void glGenTextures(int n, int[] t, int o) { gen(n, t, o); for (int i = 0; i < n; i++) alive.add(t[o + i]); }
    public static synchronized void glDeleteTextures(int n, int[] t, int o) {
        for (int i = 0; i < n; i++) { int x = t[o + i]; if (x != 0 && alive.remove(x)) { freed.add(x); freedOrder.add(x); storageless.remove(x); } }
    }
    public static synchronized boolean glIsTexture(int t) { return alive.contains(t); }
    public static synchronized void glFramebufferTexture2D(int target, int attachment, int texTarget, int tex, int level) {
        attached.put(target == 0x8D40 ? 0x8CA9 : target, tex);
        if (attachment == 0x8CE0) framebufferTextures.put(target == 0x8CA8 ? readFramebuffer : drawFramebuffer, tex);
        if (tex != 0 && !alive.contains(tex)) deadUses.add("attach dead " + tex);
    }
    public static synchronized int glCheckFramebufferStatus(int target) {
        Integer t = attached.get(target == 0x8D40 ? 0x8CA9 : target);
        if (failOneIn > 0 && target != 0x8CA8 && failures.nextInt(failOneIn) == 0) return 0x8CD6;
        return t != null && alive.contains(t) && !storageless.contains(t) ? 0x8CD5 : 0x8CD6;
    }
    public static synchronized int glGetError() { int e = pendingError; pendingError = 0; return e; }
    public static synchronized void glGenFramebuffers(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = nextFramebuffer++; }
    public static void glGenBuffers(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = 200000 + i; }
    public static void glGenVertexArrays(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = 300000 + i; }
    public static void glGetIntegerv(int p, int[] v, int o) { v[o] = 0; }
    public static String glGetString(int name) { return "host"; }
    public static boolean glIsEnabled(int cap) { return false; }

    public static synchronized void glActiveTexture(int a) { activeUnit = a - 0x84C0; }
    public static void glBindBuffer(int a, int b) {}
    public static synchronized void glBindFramebuffer(int a, int b) {
        if (a == 0x8D40 || a == 0x8CA9) drawFramebuffer = b;
        if (a == 0x8D40 || a == 0x8CA8) readFramebuffer = b;
    }
    public static synchronized void glBindTexture(int a, int b) {
        if (a != 0x0DE1) return;
        boundTexture = b;
        unitTextures.put(activeUnit, b);
        if (b != 0 && !alive.contains(b)) deadUses.add("bind dead " + b);
    }
    public static void glBindVertexArray(int a) {}
    public static void glBlendFunc(int a, int b) {}
    public static void glBlendFuncSeparate(int a, int b, int c, int d) {}
    public static synchronized void glBlitFramebuffer(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j) {
        if (failBlitAt > 0 && --failBlitAt == 0) { if (pendingError == 0) pendingError = 0x0506; return; }
        Integer src = attached.get(0x8CA8), dst = attached.get(0x8CA9);
        blits.add(new int[] { src == null ? 0 : src, dst == null ? 0 : dst });
    }
    public static synchronized void glBufferData(int a, int b, Buffer c, int d) {
        if (!recordSubmits || a != 0x8892) return;
        if (c instanceof java.nio.FloatBuffer) {
            java.nio.FloatBuffer f = ((java.nio.FloatBuffer) c).duplicate();
            arrayData = new float[Math.min(f.remaining(), b / 4)];
            f.get(arrayData);
        } else arrayData = new float[0];
    }
    public static void glClear(int a) {}
    public static void glClearColor(float a, float b, float c, float d) {}
    public static void glColorMask(boolean a, boolean b, boolean c, boolean d) {}
    public static void glDeleteBuffers(int n, int[] t, int o) {}
    public static void glDeleteFramebuffers(int n, int[] t, int o) {}
    public static void glDeleteProgram(int a) {}
    public static void glDeleteShader(int a) {}
    public static void glDeleteVertexArrays(int n, int[] t, int o) {}
    public static void glDisable(int a) {}
    public static void glDrawArrays(int a, int b, int c) {}
    public static synchronized void glDrawArraysInstanced(int a, int b, int c, int d) {
        if (!recordSubmits) return;
        Integer target = framebufferTextures.get(drawFramebuffer);
        submits.add(new Draw(target == null ? 0 : target, d, arrayData));
    }
    public static void glDrawBuffers(int n, int[] t, int o) {}
    public static void glEnable(int a) {}
    public static void glEnableVertexAttribArray(int a) {}
    public static synchronized void glFinish() { if (recordSubmits) submits.add("flush"); }
    public static void glPixelStorei(int a, int b) {}
    public static void glReadBuffer(int a) {}
    public static void glReadPixels(int a, int b, int c, int d, int e, int f, Buffer g) {}
    public static void glScissor(int a, int b, int c, int d) {}
    public static synchronized void glTexImage2D(int a, int b, int c, int d, int e, int f, int g, int h, Buffer i) {
        if (a != 0x0DE1 || boundTexture == 0) return;
        if (outOfMemoryAt > 0 && --outOfMemoryAt == 0) { storageless.add(boundTexture); if (pendingError == 0) pendingError = 0x0505; return; }
        if (refuseStorageAt > 0 && --refuseStorageAt == 0) storageless.add(boundTexture); else storageless.remove(boundTexture);
    }
    public static void glTexParameteri(int a, int b, int c) {}
    public static void glTexSubImage2D(int a, int b, int c, int d, int e, int f, int g, int h, Buffer i) {
        if (outOfMemoryAtUpload > 0 && --outOfMemoryAtUpload == 0 && pendingError == 0) pendingError = 0x0505;
    }
    public static void glUniform1f(int a, float b) {}
    public static void glUniform1i(int a, int b) {}
    public static void glUniform2f(int a, float b, float c) {}
    public static void glUniform3f(int a, float b, float c, float d) {}
    public static void glUniform4f(int a, float b, float c, float d, float e) {}
    public static void glUniformMatrix3fv(int a, int b, boolean c, float[] d, int e) {}
    public static void glVertexAttribDivisor(int a, int b) {}
    public static void glVertexAttribPointer(int a, int b, int c, boolean d, int e, int f) {}
    public static void glVertexAttribIPointer(int a, int b, int c, int d, int e) {}
    public static void glViewport(int a, int b, int c, int d) {}
    // Programs and uniforms: a test may stub a GlProgram (LineEditTextureOwnershipTest); nothing is drawn.
    public static void glUseProgram(int a) {}
    public static int glGetUniformLocation(int program, String name) { return -1; }
    public static void glUniform2i(int a, int b, int c) {}
    public static void glUniform4i(int a, int b, int c, int d, int e) {}
    public static void glUniform2iv(int a, int b, int[] c, int d) {}
    public static void glUniform4fv(int a, int b, float[] c, int d) {}
    public static void glUniform4fv(int a, int b, java.nio.FloatBuffer c) {}
    public static void glUniformMatrix2fv(int a, int b, boolean c, float[] d, int e) {}
    public static void glBlendEquation(int a) {}
    public static void glClearBufferfv(int a, int b, float[] c, int d) {}
    public static void glClearBufferfv(int a, int b, java.nio.FloatBuffer c) {}
    public static void glDisableVertexAttribArray(int a) {}
    public static void glVertexAttrib2f(int a, float b, float c) {}
    public static void glVertexAttrib4f(int a, float b, float c, float d, float e) {}
    public static synchronized void glFlush() { if (recordSubmits) submits.add("flush"); }
    public static void glGenerateMipmap(int a) {}
    public static void glGetFloatv(int p, float[] v, int o) { v[o] = 0f; }
    public static void glGetBooleanv(int p, boolean[] v, int o) { v[o] = false; }
}
