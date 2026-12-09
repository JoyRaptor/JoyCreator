package com.fadcam.vislab.gl;

import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.textlab.TlShape;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Particles born off a picture (TX-i / W1-P039: "sparks off my logo", "embers off the words"): each
 * Particles layer whose Born from is a picture keeps that picture's outline and inside as a small float
 * texture of birthplaces ({@link TlShape#emitter}, TextLab's outline maths), made once per picture on the
 * GL thread and read by {@code particles_sim.frag} as {@code uShape}. GL thread only.
 */
final class ShapeEmitters {

    private static final String TAG = "VisShape";
    /** The picture is measured at most this many pixels across: enough for a clean outline, quick to make. */
    private static final int MEASURE = 384;

    private static final class Entry {
        int tex;
        String ref;
    }

    private final IdentityHashMap<Object, Entry> byLayer = new IdentityHashMap<>();
    private int empty;

    /** The birthplace texture for this layer's picture ({@code ref}, null = the default emblem), made on first use. */
    int texture(@NonNull Object layer, @Nullable String ref, @Nullable VisRenderer.ImageSource src) {
        Entry e = byLayer.get(layer);
        if (e != null && Objects.equals(e.ref, ref)) return e.tex;
        if (e == null) byLayer.put(layer, e = new Entry());
        else if (e.tex != 0) GLES30.glDeleteTextures(1, new int[]{e.tex}, 0);
        e.ref = ref;
        Bitmap b = src != null ? src.bitmap(ref) : null;
        long t0 = System.nanoTime();
        float[] pts;
        try {
            pts = b != null && !b.isRecycled() ? points(b) : blank();
        } catch (RuntimeException ex) {
            Log.w(TAG, "picture outline not made", ex);
            pts = blank();
        }
        e.tex = upload(pts);
        Log.i(TAG, "picture outline made in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        return e.tex;
    }

    /** A texture with no birthplaces, for a sampler no branch reads (keeps every program's samplers valid). */
    int empty() {
        if (empty == 0) empty = upload(blank());
        return empty;
    }

    /** Layers no longer in the look give their texture back. */
    void prune(@NonNull Set<Object> alive) {
        Iterator<Map.Entry<Object, Entry>> it = byLayer.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Object, Entry> en = it.next();
            if (alive.contains(en.getKey())) continue;
            if (en.getValue().tex != 0) GLES30.glDeleteTextures(1, new int[]{en.getValue().tex}, 0);
            it.remove();
        }
    }

    void free() {
        for (Entry e : byLayer.values()) if (e.tex != 0) GLES30.glDeleteTextures(1, new int[]{e.tex}, 0);
        byLayer.clear();
        if (empty != 0) GLES30.glDeleteTextures(1, new int[]{empty}, 0);
        empty = 0;
    }

    /** The context is gone: forget the ids without deleting them. */
    void contextLost() {
        byLayer.clear();
        empty = 0;
    }

    @NonNull
    private static float[] points(@NonNull Bitmap src) {
        boolean gpuOnly = android.os.Build.VERSION.SDK_INT >= 26 && src.getConfig() == Bitmap.Config.HARDWARE;
        Bitmap b = gpuOnly ? src.copy(Bitmap.Config.ARGB_8888, false) : src;   // a GPU-only bitmap cannot be read
        int w = b.getWidth(), h = b.getHeight();
        float s = Math.min(1f, (float) MEASURE / Math.max(w, h));
        if (s < 1f) {
            Bitmap scaled = Bitmap.createScaledBitmap(b, Math.max(4, Math.round(w * s)), Math.max(4, Math.round(h * s)), true);
            if (b != src && b != scaled) b.recycle();
            b = scaled;
            w = b.getWidth();
            h = b.getHeight();
        }
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        if (b != src) b.recycle();
        boolean opaque = true;
        for (int i = 0; i < px.length; i++) {
            px[i] = px[i] >>> 24;
            if (px[i] < 250) opaque = false;
        }
        if (opaque) Log.i(TAG, "picture has no see-through parts: particles come off its frame");
        return TlShape.emitter(px, w, h);
    }

    @NonNull
    private static float[] blank() {
        float[] f = new float[TlShape.COLS * TlShape.ROWS * 4];
        for (int i = 0; i < f.length; i += 4) f[i] = TlShape.NONE;
        return f;
    }

    private static int upload(@NonNull float[] pts) {
        int[] id = new int[1];
        GLES30.glGenTextures(1, id, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0]);
        FloatBuffer fb = ByteBuffer.allocateDirect(pts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(pts).position(0);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, TlShape.COLS, TlShape.ROWS, 0,
                GLES30.GL_RGBA, GLES30.GL_FLOAT, fb);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        return id[0];
    }
}
