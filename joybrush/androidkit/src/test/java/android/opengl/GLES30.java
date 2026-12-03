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
    private static final Set<Integer> alive = new HashSet<>();
    private static final Map<Integer, Integer> attached = new HashMap<>();

    /** One in this many new framebuffer checks says incomplete, as a phone short of graphics memory does (0 = never). */
    public static int failOneIn = 0;
    private static java.util.Random failures = new java.util.Random(1);

    /** Forget every name (call at the start of a test). */
    public static synchronized void reset() { nextName = 1; freed.clear(); alive.clear(); attached.clear(); failOneIn = 0; failures = new java.util.Random(1); }
    public static synchronized Set<Integer> liveTextures() { return new HashSet<>(alive); }

    private static synchronized void gen(int n, int[] out, int offset) {
        for (int i = 0; i < n; i++) {
            Integer reuse = freed.pollFirst();
            out[offset + i] = reuse != null ? reuse : nextName++;
        }
    }
    public static synchronized void glGenTextures(int n, int[] t, int o) { gen(n, t, o); for (int i = 0; i < n; i++) alive.add(t[o + i]); }
    public static synchronized void glDeleteTextures(int n, int[] t, int o) {
        for (int i = 0; i < n; i++) { int x = t[o + i]; if (x != 0 && alive.remove(x)) freed.add(x); }
    }
    public static synchronized boolean glIsTexture(int t) { return alive.contains(t); }
    public static synchronized void glFramebufferTexture2D(int target, int attachment, int texTarget, int tex, int level) { attached.put(target == 0x8D40 ? 0x8CA9 : target, tex); }
    public static synchronized int glCheckFramebufferStatus(int target) {
        Integer t = attached.get(target == 0x8D40 ? 0x8CA9 : target);
        if (failOneIn > 0 && target != 0x8CA8 && failures.nextInt(failOneIn) == 0) return 0x8CD6;
        return t != null && alive.contains(t) ? 0x8CD5 : 0x8CD6;
    }
    public static int glGetError() { return 0; }
    public static void glGenFramebuffers(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = 100000 + i; }
    public static void glGenBuffers(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = 200000 + i; }
    public static void glGenVertexArrays(int n, int[] t, int o) { for (int i = 0; i < n; i++) t[o + i] = 300000 + i; }
    public static void glGetIntegerv(int p, int[] v, int o) { v[o] = 0; }
    public static String glGetString(int name) { return "host"; }
    public static boolean glIsEnabled(int cap) { return false; }

    public static void glActiveTexture(int a) {}
    public static void glBindBuffer(int a, int b) {}
    public static void glBindFramebuffer(int a, int b) {}
    public static void glBindTexture(int a, int b) {}
    public static void glBindVertexArray(int a) {}
    public static void glBlendFunc(int a, int b) {}
    public static void glBlendFuncSeparate(int a, int b, int c, int d) {}
    public static void glBlitFramebuffer(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j) {}
    public static void glBufferData(int a, int b, Buffer c, int d) {}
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
    public static void glDrawArraysInstanced(int a, int b, int c, int d) {}
    public static void glDrawBuffers(int n, int[] t, int o) {}
    public static void glEnable(int a) {}
    public static void glEnableVertexAttribArray(int a) {}
    public static void glFinish() {}
    public static void glPixelStorei(int a, int b) {}
    public static void glReadBuffer(int a) {}
    public static void glReadPixels(int a, int b, int c, int d, int e, int f, Buffer g) {}
    public static void glScissor(int a, int b, int c, int d) {}
    public static void glTexImage2D(int a, int b, int c, int d, int e, int f, int g, int h, Buffer i) {}
    public static void glTexParameteri(int a, int b, int c) {}
    public static void glTexSubImage2D(int a, int b, int c, int d, int e, int f, int g, int h, Buffer i) {}
    public static void glUniform1f(int a, float b) {}
    public static void glUniform1i(int a, int b) {}
    public static void glUniform2f(int a, float b, float c) {}
    public static void glUniform3f(int a, float b, float c, float d) {}
    public static void glUniform4f(int a, float b, float c, float d, float e) {}
    public static void glUniformMatrix3fv(int a, int b, boolean c, float[] d, int e) {}
    public static void glVertexAttribDivisor(int a, int b) {}
    public static void glVertexAttribPointer(int a, int b, int c, boolean d, int e, int f) {}
    public static void glViewport(int a, int b, int c, int d) {}
}
