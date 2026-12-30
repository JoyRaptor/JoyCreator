package com.fadcam.looks;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashSet;
import java.util.Set;

import cc.joycreator.torch.Lamp;
import cc.joycreator.torch.TorchBeat;

/** The phone's real lamp, as Android itself reports it: it lights, and goes out by itself. No camera picture, no sound. */
@RunWith(AndroidJUnit4.class)
public final class TorchRealTest {

    @Test
    public void theLampLightsAndGoesOutByItself() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeTrue("SKIPPED: needs a lamp", app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH));
        CameraManager cameras = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
        Set<String> lit = new HashSet<>();
        CameraManager.TorchCallback ear = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String id, boolean on) {
                synchronized (lit) {
                    if (on) lit.add(id); else lit.remove(id);
                }
            }
        };
        cameras.registerTorchCallback(ear, new Handler(Looper.getMainLooper()));
        Lamp lamp = Lamp.of(app);
        TorchBeat was = lamp.beat();
        boolean ours = false;
        try {
            Thread.sleep(1500);
            synchronized (lit) { assumeFalse("SKIPPED: somebody's lamp is already on: left alone", !lit.isEmpty()); }
            lamp.beat(TorchBeat.STEADY);
            Thread.sleep(300);
            ours = true;
            InstrumentationRegistry.getInstrumentation().runOnMainSync(lamp::toggle);
            assertTrue("the real lamp lights", until(lit, true, 8000));
            lamp.offAfter(3000);
            long from = System.currentTimeMillis();
            assertTrue("it goes out by itself", until(lit, false, 12_000));
            Log.i("OwedLook", "PASS  torch lit, and out by itself after " + (System.currentTimeMillis() - from) + " ms (3000 asked)");
        } finally {
            if (ours) {
                lamp.out();
                lamp.offAfter(0);
                lamp.beat(was);
                Thread.sleep(800);
            }
            cameras.unregisterTorchCallback(ear);
        }
    }

    private static boolean until(Set<String> lit, boolean on, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            synchronized (lit) {
                if (lit.isEmpty() != on) return true;
            }
            Thread.sleep(100);
        }
        return false;
    }
}
