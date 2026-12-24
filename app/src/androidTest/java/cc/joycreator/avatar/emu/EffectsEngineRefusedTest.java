package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.compositor.FxPreviewTextureView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A phone that refuses Studio's effects engine keeps the film: the editor is told on the main thread. It was told on the
 * engine's own, the player there refused to be touched, and the whole app closed as a project opened (12-24, the demo
 * project in the walk at the biggest text). Refused here by a picture surface that is already gone.
 */
@RunWith(AndroidJUnit4.class)
public class EffectsEngineRefusedTest {
    @Test public void theEditorIsToldOnTheMainThread() throws Exception {
        Thread[] told = new Thread[1];
        CountDownLatch once = new CountDownLatch(1);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            FxPreviewTextureView v = new FxPreviewTextureView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            v.setSurfaceListener(new FxPreviewTextureView.SurfaceListener() {
                @Override public void onFxInputSurfaceReady(@NonNull Surface surface) { }
                @Override public void onFxInputSurfaceLost() {
                    told[0] = Thread.currentThread();
                    once.countDown();
                }
            });
            SurfaceTexture gone = new SurfaceTexture(0);
            gone.release();
            v.onSurfaceTextureAvailable(gone, 64, 64);
        });
        assertTrue("the editor hears that the engine is not there", once.await(20, TimeUnit.SECONDS));
        assertEquals("on the main thread", Looper.getMainLooper().getThread(), told[0]);
    }
}
