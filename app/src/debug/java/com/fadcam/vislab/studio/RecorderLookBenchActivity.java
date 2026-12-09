package com.fadcam.vislab.studio;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * DEBUG BUILDS ONLY (W1-P042 proof on a real GPU): drives {@link RecorderLook} exactly as the screen recorder does,
 * without a screen recording (whose consent dialog an agent may not tap): the recorder's audio thread feeds 16-bit
 * mono PCM (here a synthetic 120 bpm kick and a bass hum) and its compositing thread asks for one strip picture per
 * frame at 30 fps for the strip size of a 1080x1920 recording (1080 x 18%). Saves a few pictures and logs the time each
 * renderFrame call took on the calling thread (the recorder's budget is about 4 ms) and how many frames came back.
 *
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.vislab.studio.RecorderLookBenchActivity -e look northern-lights
 * results: adb logcat -s RecorderLookBench ; pictures in files/recorder-look-bench/ (run-as)</pre>
 */
public final class RecorderLookBenchActivity extends Activity {
    private static final String TAG = "RecorderLookBench";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String look = getIntent().getStringExtra("look");
        if (look == null) look = "northern-lights";
        final String id = look;
        final int seconds = getIntent().getIntExtra("seconds", 8);
        final int bw = getIntent().getIntExtra("w", 1080), bh = getIntent().getIntExtra("h", Math.round(1920 * 0.18f));
        new Thread(() -> run(id, seconds, bw, bh), "recorder-look-bench").start();
    }

    private void run(String lookId, int seconds, int w, int h) {
        final int rate = 48000;
        final RecorderLook rl = new RecorderLook(this, lookId, rate);
        File dir = new File(getFilesDir(), "recorder-look-bench");
        if (dir.isDirectory()) for (File f : dir.listFiles()) f.delete();
        dir.mkdirs();
        // The recorder's audio thread: 20 ms blocks.
        final boolean[] stop = {false};
        Thread audio = new Thread(() -> {
            int block = rate / 50;
            ByteBuffer buf = ByteBuffer.allocateDirect(block * 2).order(ByteOrder.LITTLE_ENDIAN);
            long n = 0;
            while (!stop[0]) {
                buf.clear();
                for (int i = 0; i < block; i++, n++) {
                    double t = n / (double) rate;
                    double beat = t % 0.5;                                   // 120 bpm
                    double kick = Math.exp(-beat * 18) * Math.sin(2 * Math.PI * (55 + 90 * Math.exp(-beat * 30)) * t);
                    double hum = 0.25 * Math.sin(2 * Math.PI * 82 * t) + 0.08 * Math.sin(2 * Math.PI * 3300 * t) * ((n / 2400) % 2);
                    buf.putShort((short) Math.max(-32767, Math.min(32767, (kick * 0.8 + hum) * 26000)));
                }
                buf.flip();
                rl.onPcm(buf, block * 2);
                SystemClock.sleep(20);
            }
        }, "bench-audio");
        audio.start();
        int frames = seconds * 30, got = 0, saved = 0, distinct = 0;
        long worstNs = 0, sumNs = 0;
        int lastHash = 0;
        long firstAt = -1, t0 = SystemClock.uptimeMillis();
        for (int k = 0; k < frames; k++) {
            long a = System.nanoTime();
            Bitmap bmp = rl.renderFrame(w, h, 2.625f);
            long d = System.nanoTime() - a;
            sumNs += d;
            worstNs = Math.max(worstNs, d);
            if (bmp != null) {
                got++;
                if (firstAt < 0) firstAt = SystemClock.uptimeMillis() - t0;
                int hash = bmp.getPixel(bmp.getWidth() / 3, bmp.getHeight() / 2) ^ (bmp.getPixel(bmp.getWidth() * 2 / 3, bmp.getHeight() / 3) * 31);
                if (hash != lastHash) distinct++;
                lastHash = hash;
                if (k % 60 == 59 && saved < 4) {
                    try (FileOutputStream o = new FileOutputStream(new File(dir, "strip_" + k + ".png"))) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
                        saved++;
                    } catch (Exception e) {
                        Log.w(TAG, "save failed", e);
                    }
                }
            }
            SystemClock.sleep(33);
        }
        stop[0] = true;
        Log.i(TAG, String.format(java.util.Locale.US,
                "look=%s frames=%d pictures=%d firstPictureAfterMs=%d changed=%d meanCallMs=%.3f worstCallMs=%.3f saved=%d size=%dx%d",
                lookId, frames, got, firstAt, distinct, sumNs / 1e6 / frames, worstNs / 1e6, saved, w, h));
        // The recording ended: no more frames are asked for; the look must let go of its GL thread by itself.
        SystemClock.sleep(10000);
        Bitmap after = rl.renderFrame(w, h, 2.625f);
        Log.i(TAG, "after 10 s without frames: " + (after == null ? "released (no picture)" : "STILL DRAWING"));
        Log.i(TAG, "done");
        runOnUiThread(this::finish);
    }
}
