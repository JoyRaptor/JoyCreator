package com.fadcam.ui.faditor.audio.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.audio.DeepFilterNet;
import com.fadcam.ui.faditor.audio.OrtDfnModel;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * EMU-ORT: ONNX Runtime's start-up provider is removed from the manifest, so nothing loads the engine when the app
 * opens. This proves "Remove background noise" (DeepFilterNet3 on ONNX Runtime) still loads the engine itself and
 * cleans a sound: 3 s of a hummed tone in loud noise goes in, the same length comes out, finite, with the noise
 * lowered. Phones only: the emulator's ARM translation cannot run the engine.
 */
@RunWith(AndroidJUnit4.class)
public final class DfnOnPhoneTest {
    private static final String TAG = "DfnOnPhone";

    @Test public void removeBackgroundNoiseStillRuns() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        OrtDfnModel model = new OrtDfnModel(asset(app, "deepfilternet3/enc.onnx"),
                asset(app, "deepfilternet3/erb_dec.onnx"), asset(app, "deepfilternet3/df_dec.onnx"), 2);
        int n = 48000 * 3;
        File in = new File(app.getCacheDir(), "emu-ort-in.f32"), out = new File(app.getCacheDir(), "emu-ort-out.f32");
        ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
        Random r = new Random(7);
        for (int i = 0; i < n; i++) {
            double t = i / 48000.0;
            float voice = (float) (0.2 * Math.sin(2 * Math.PI * 220 * t) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 3 * t)));
            b.putFloat(voice + (float) (r.nextGaussian() * 0.15));
        }
        try (FileOutputStream f = new FileOutputStream(in)) { f.write(b.array()); }
        long t0 = System.nanoTime();
        DeepFilterNet.processFile(in, out, model, true, null, null);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals("the cleaned sound is the same length", in.length(), out.length());
        double rmsIn = rms(in), rmsOut = rms(out);
        String line = "3 s cleaned in " + ms + " ms; level in " + String.format("%.4f", rmsIn) + " out " + String.format("%.4f", rmsOut);
        Log.i(TAG, line);
        assertTrue("the cleaned sound is finite and not silent: " + line, rmsOut > 1e-4 && !Double.isNaN(rmsOut));
        assertTrue("the noise is lowered: " + line, rmsOut < rmsIn);
        in.delete();
        out.delete();
    }

    private static double rms(File f) throws Exception {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] all = new byte[(int) raf.length()];
            raf.readFully(all);
            ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            double s = 0;
            int n = all.length / 4;
            for (int i = 0; i < n; i++) { float v = b.getFloat(); s += v * v; }
            return Math.sqrt(s / n);
        }
    }

    private static byte[] asset(Context app, String name) throws Exception {
        try (InputStream is = app.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            for (int k; (k = is.read(buf)) > 0; ) o.write(buf, 0, k);
            return o.toByteArray();
        }
    }
}
