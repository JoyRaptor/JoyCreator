package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.ChromaKeyTextureView;
import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * The effects preview's surface is taken away while the engine is still starting, as a slow phone does when the editor
 * lays itself out twice. Nothing may be handed that dead surface afterwards: the film played into it and stayed black
 * until the editor was opened again (a messy film on the emulator, 12-25). The surface after it works.
 */
@RunWith(AndroidJUnit4.class)
public final class PreviewSurfaceTest {
    private final List<String> said = new ArrayList<>();
    private Surface last;

    @Test public void effects() throws Exception {
        FxPreviewTextureView[] v = new FxPreviewTextureView[1];
        onMain(() -> {
            v[0] = new FxPreviewTextureView(context());
            v[0].setSurfaceListener(new FxPreviewTextureView.SurfaceListener() {
                @Override public void onFxInputSurfaceReady(@NonNull Surface s) { ready(s); }
                @Override public void onFxInputSurfaceLost() { said.add("lost"); }
                @Override public void onFxPipSurfaceReady(@NonNull Surface s, int slot) { if (!s.isValid()) said.add("dead layer"); }
            });
        });
        goes(v[0]);
    }

    @Test public void colourKey() throws Exception {
        ChromaKeyTextureView[] v = new ChromaKeyTextureView[1];
        onMain(() -> {
            v[0] = new ChromaKeyTextureView(context());
            v[0].setSurfaceListener(new ChromaKeyTextureView.SurfaceListener() {
                @Override public void onKeyedInputSurfaceReady(@NonNull Surface s) { ready(s); }
                @Override public void onKeyedInputSurfaceLost() { said.add("lost"); }
            });
        });
        goes(v[0]);
    }

    private void goes(android.view.TextureView.SurfaceTextureListener v) throws Exception {
        SurfaceTexture one = new SurfaceTexture(false), two = new SurfaceTexture(false);
        one.setDefaultBufferSize(640, 360);
        two.setDefaultBufferSize(640, 360);
        onMain(() -> {
            v.onSurfaceTextureAvailable(one, 640, 360);
            v.onSurfaceTextureDestroyed(one);
        });
        Thread.sleep(1500);
        onMain(() -> assertEquals("taken away while it was starting", "[lost]", said.toString()));
        onMain(() -> v.onSurfaceTextureAvailable(two, 640, 360));
        Thread.sleep(3000);
        onMain(() -> {
            assertEquals("the next one", "[lost, ready]", said.toString());
            assertTrue("the next one is alive", last.isValid());
            v.onSurfaceTextureDestroyed(two);
        });
    }

    private void ready(Surface s) {
        said.add(s.isValid() ? "ready" : "ready but dead");
        last = s;
    }

    private static Context context() { return MotionEmu.ins().getTargetContext(); }
}
