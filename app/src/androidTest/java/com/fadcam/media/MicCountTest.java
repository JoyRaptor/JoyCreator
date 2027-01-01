package com.fadcam.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * CAP-screensound: nobody reads the microphone for a while, so it throws sound away. Does Android's count of samples go on for what
 * it threw away? And does the app's own clock put the sound after it in its right place? Nothing is recorded, only numbers are
 * kept (log tag MicCount).
 *
 * <p>ON A REAL PHONE ONLY WITH THE OWNER THERE: it opens the real microphone in the owner's room. So never from a phone queue, and
 * it skips itself on a phone unless it is given {@code ownerIsThere=true}.</p>
 */
@RunWith(AndroidJUnit4.class)
public class MicCountTest {
    private static final String TAG = "MicCount";
    private static final int RATE = 48_000;
    private static final int[] STALLS_MS = {500, 1300, 1300, 2000, 1300, 3000};

    private AudioRecord mic;
    private MicReader reader;
    private final AudioTimestamp stamp = new AudioTimestamp();
    private final byte[] pcm = new byte[4096];
    private long began, read;

    /** What is seen when the microphone has been emptied. */
    private static final class Seen {
        boolean stamped;
        /** How much more Android has counted than was read; how much less was read than time has passed; how late the app's clock puts the newest sound. All in ms. */
        double ahead, missing, behind;
    }

    @Test public void whatIsThrownAway() {
        Instrumentation ins = InstrumentationRegistry.getInstrumentation();
        android.content.Context app = ins.getTargetContext();
        boolean emulator = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        Assume.assumeTrue("SKIPPED: a real phone's microphone is opened only with its owner there",
                emulator || "true".equals(InstrumentationRegistry.getArguments().getString("ownerIsThere")));
        if (emulator) {
            ins.getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        }
        Assume.assumeTrue("SKIPPED: the app may not hear the microphone",
                app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
        int least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        mic = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(least * 2, RATE * 2));
        try {
            assertEquals("the microphone does not open", AudioRecord.STATE_INITIALIZED, mic.getState());
            reader = new MicReader(mic, RATE, 1, null, null);
            began = System.nanoTime();
            mic.startRecording();
            Log.i(TAG, "Android " + Build.VERSION.SDK_INT + ", its store holds " + ms(mic.getBufferSizeInFrames()) + " ms, twice the least would be " + ms(least) + " ms");
            Seen first = quiet(3000);
            say("before", first, first);
            Seen last = first;
            double thrown = 0, counted = 0;
            for (int stall : STALLS_MS) {
                SystemClock.sleep(stall);
                Seen now = quiet(2500);
                say("after " + stall + " ms without a reader", last, now);
                thrown += now.missing - last.missing;
                counted += now.ahead - last.ahead;
                last = now;
            }
            Log.i(TAG, String.format(Locale.US, "in all %.0f ms were thrown away, and Android's count ran ahead by %.0f ms: it %s; the app's clock puts the newest sound %.0f ms behind now, before it was %.0f",
                    thrown, counted, !last.stamped ? "gave no time" : counted > thrown / 2 ? "COUNTS what it threw away" : "does NOT count what it threw away", last.behind, first.behind));
            assertTrue("nothing was thrown away, so nothing was tried: " + thrown, thrown > 1000);
            assertTrue("the sound stands " + Math.round(last.behind - first.behind) + " ms too early after the microphone threw some away", last.behind - first.behind < 100);
        } finally {
            mic.release();
        }
    }

    private static double ms(long samples) { return samples * 1000.0 / RATE; }

    /** Reads for so long without a stop, as the recorders do, and looks each time the microphone is empty; the smallest of each in the last second is the truest. */
    private Seen quiet(long howLong) {
        Seen s = new Seen();
        s.ahead = s.missing = s.behind = Double.MAX_VALUE;
        long end = SystemClock.elapsedRealtime() + howLong;
        while (SystemClock.elapsedRealtime() < end) {
            int n = reader.read(pcm, pcm.length, () -> SystemClock.elapsedRealtime() < end);
            if (n <= 0) continue;
            read += n / 2;
            long now = System.nanoTime();
            if (SystemClock.elapsedRealtime() < end - 1000) continue;
            s.missing = Math.min(s.missing, (now - began) / 1e6 - ms(read));
            s.behind = Math.min(s.behind, (now - reader.heardAt()) / 1e6 - ms(n / 2));
            if (mic.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) != AudioRecord.SUCCESS) continue;
            s.stamped = true;
            s.ahead = Math.min(s.ahead, ms(stamp.framePosition) + (now - stamp.nanoTime) / 1e6 - ms(read));
        }
        assertTrue("the microphone gives nothing", s.missing < Double.MAX_VALUE);
        if (!s.stamped) s.ahead = 0;
        return s;
    }

    private static void say(String when, Seen was, Seen now) {
        Log.i(TAG, String.format(Locale.US, "%s: thrown away %.0f ms, Android's count %.0f ms ahead of what was read (%+.0f)%s, the app's clock has the newest sound %.0f ms behind now (%+.0f)",
                when, now.missing - was.missing, now.ahead, now.ahead - was.ahead, now.stamped ? "" : " (it gave no time)", now.behind, now.behind - was.behind));
    }
}
