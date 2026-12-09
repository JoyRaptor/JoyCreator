package com.fadcam.vislab.packs;

import android.content.Context;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.gl.VisRenderer;
import com.fadcam.vislab.model.VisKnob;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.studio.OffscreenGl;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Runs a pack element's test (W1-P038, thresholds in {@link TestVerdict}) on a GL thread of its own: the element is
 * built and drawn by a real {@link VisRenderer}, from the shared registry and shader library plus this one element, so
 * the test draws exactly what the room, Studio and the recorder would. Nothing shared changes until it passes.
 *
 * <p>A shader that hangs the GPU never answers: after {@link TestVerdict#TIMEOUT_MS} the verdict is "timed out" and the
 * stuck thread is left to the driver.</p>
 */
final class ElementTester {

    private static final String TAG = "VisPackElements";

    private ElementTester() {}

    /** Main thread in, main thread out. */
    static void run(@NonNull Context app, @NonNull PackElement e, @NonNull Consumer<TestVerdict> done) {
        Handler main = new Handler(Looper.getMainLooper());
        AtomicBoolean answered = new AtomicBoolean();
        OffscreenGl gl = new OffscreenGl();
        Runnable timeout = () -> {
            if (!answered.compareAndSet(false, true)) return;
            TestVerdict v = TestVerdict.timedOut();
            FLog.w(TAG, e.typeId + " test: " + v.detail);
            done.accept(v);
            gl.quit();
        };
        main.postDelayed(timeout, TestVerdict.TIMEOUT_MS);
        gl.handler().post(() -> {   // queued after the context's own set-up
            TestVerdict v = measure(app, gl, e);
            gl.quit();
            if (!answered.compareAndSet(false, true)) return;
            main.removeCallbacks(timeout);
            FLog.i(TAG, e.typeId + " test " + v.outcome + ": " + v.detail);
            main.post(() -> done.accept(v));
        });
    }

    /** GL thread. */
    @NonNull
    private static TestVerdict measure(@NonNull Context app, @NonNull OffscreenGl gl, @NonNull PackElement e) {
        if (!gl.ready()) return TestVerdict.didNotBuild("no GL context for the test");
        VisLab v = VisLab.get(app);
        VisRenderer r = new VisRenderer(v.shaders().with(e.fragName, e.fragSource), v.types().withPackType(e.type));
        try {
            r.init();
            r.setTransparent(true);
            int fbo = gl.framebuffer(TestVerdict.W, TestVerdict.H);
            Features f = new Features();
            String[] error = new String[1];
            float[] empty = frames(r, look(null, false), f, fbo, error);
            float[] defaults = frames(r, look(e, false), f, fbo, error);
            float[] max = error[0] == null ? frames(r, look(e, true), f, fbo, error) : new float[0];
            return TestVerdict.judge(error[0], empty, defaults, max);
        } catch (RuntimeException ex) {
            FLog.w(TAG, e.typeId + " test threw", ex);
            return TestVerdict.didNotBuild(String.valueOf(ex.getMessage()));
        } finally {
            try {
                r.release();
            } catch (RuntimeException ignored) {
                // the context is going anyway
            }
        }
    }

    /** Draws a look: {@link TestVerdict#WARM} frames, then {@link TestVerdict#TIMED} timed ones (ms each). */
    @NonNull
    private static float[] frames(@NonNull VisRenderer r, @NonNull VisScene look, @NonNull Features f, int fbo,
                                  @NonNull String[] error) {
        r.setScene(look);
        float[] ms = new float[TestVerdict.TIMED];
        for (int i = 0; i < TestVerdict.WARM + TestVerdict.TIMED; i++) {
            long t0 = System.nanoTime();
            r.render(f, i / 30.0, 1 / 30.0, fbo, TestVerdict.W, TestVerdict.H);
            GLES30.glFinish();
            long t1 = System.nanoTime();
            String err = r.lastError();
            if (err != null && error[0] == null) error[0] = err;
            if (i >= TestVerdict.WARM) ms[i - TestVerdict.WARM] = (t1 - t0) / 1e6f;
        }
        return ms;
    }

    /** A look of only this element (null: no layers), its knobs at their defaults or all at their maximum. */
    @NonNull
    private static VisScene look(@Nullable PackElement e, boolean max) {
        JsonObject o = new JsonObject();
        o.addProperty("id", "pack-element-test");
        o.addProperty("name", "Test");
        o.addProperty("background", "#000000");
        JsonArray layers = new JsonArray();
        if (e != null) {
            JsonObject L = new JsonObject();
            L.addProperty("type", e.typeId);
            JsonObject p = new JsonObject();
            if (max) for (VisKnob k : e.type.knobs) p.addProperty(k.id, k.max);
            L.add("p", p);
            layers.add(L);
        }
        o.add("layers", layers);
        return new VisScene(o);
    }
}
