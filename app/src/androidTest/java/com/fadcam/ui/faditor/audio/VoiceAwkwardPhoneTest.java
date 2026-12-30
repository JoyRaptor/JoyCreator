package com.fadcam.ui.faditor.audio;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Locale;

/**
 * Voice clean-up on awkward sound with the phone's own FFmpeg, which is older than the PC's (the rest: VoiceAwkwardTest on the
 * PC). Real phones only: that FFmpeg does not run on the cloud emulator. Nothing is played.
 */
@RunWith(AndroidJUnit4.class)
public final class VoiceAwkwardPhoneTest {
    private static final int RATE = 48_000, SECONDS = 6;
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File dir = new File(app.getCacheDir(), "TEST-voice-awkward");

    @Before public void ready() {
        Assume.assumeTrue("SKIPPED: needs a real phone", Build.SUPPORTED_ABIS[0].startsWith("arm"));
        assertTrue(dir.isDirectory() || dir.mkdirs());
    }

    @After public void back() { drop(dir); }

    private static void drop(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) drop(x);
        f.delete();
    }

    /** Something like a voice, {@code loud} times as strong as it should be and cut flat, on a left and a right side. */
    private File talk(String name, double loud, double left, double right) throws Exception {
        int n = RATE * SECONDS;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        double turn = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE, word = Math.max(0, Math.sin(2 * Math.PI * 1.5 * t));
            turn += 2 * Math.PI * (130 + 20 * Math.sin(2 * Math.PI * 0.4 * t)) / RATE;
            double v = 0;
            for (int h = 1; h <= 40; h++) v += Math.sin(h * turn) / h;
            v *= 0.2 * word * loud;
            v = Math.max(-1, Math.min(1, v));
            b.putShort((short) Math.round(v * left * 32767)).putShort((short) Math.round(v * right * 32767));
        }
        File f = new File(dir, name + ".wav");
        Files.write(f.toPath(), b.array());
        return f;
    }

    /** {loudness of both sides together in dB, peak}. */
    private double[] heard(@NonNull File f) throws Exception {
        File raw = new File(dir, f.getName() + ".f32");
        assertTrue("could not be read back", ReturnCode.isSuccess(FFmpegKit.execute(
                "-y -v error -i \"" + f.getPath() + "\" -af pan=mono|c0=c0 -ar 48000 -c:a pcm_f32le -f f32le \"" + raw.getPath() + "\"").getReturnCode()));
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(raw.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        double e = 0, peak = 0;
        int n = 0;
        for (; b.remaining() >= 4; n++) { double v = b.getFloat(); e += v * v; peak = Math.max(peak, Math.abs(v)); }
        assertTrue("its length " + n, Math.abs(n / (double) RATE - SECONDS) < 0.15);
        return new double[]{10 * Math.log10(e / n + 1e-12), peak};
    }

    private double[] baked(File f, String chain) throws Exception {
        String[] err = new String[1];
        BakedAudioCache.Result r = new BakedAudioCache(app).bakeSync(dir, new BakedAudioCache.Request(Uri.fromFile(f), 0, SECONDS * 1000L, chain), null, err);
        assertNotNull(f.getName() + ", " + chain + ": " + err[0], r);
        double[] x = heard(r.bakedFile);
        android.util.Log.i("VoiceAwkward", String.format(Locale.US, "%s, %s: %.1f dB, peak %.2f", f.getName(), chain, x[0], x[1]));
        return x;
    }

    @Test public void farTooLoudComesOutWithoutABlast() throws Exception {
        double[] x = baked(talk("toolarge", 40, 1, 1), VoiceCleanChains.MIC);
        assertTrue("the voice is there: " + x[0], x[0] > -30);
        assertTrue("no blast: " + x[1], x[1] <= 1.05);
    }

    @Test public void aVoiceIsNeverLostBetweenItsTwoSides() throws Exception {
        double plain = baked(talk("alike", 1, 1, 1), VoiceCleanChains.MIC)[0];
        double against = baked(talk("against", 1, 1, -1), VoiceCleanChains.MIC)[0];
        double one = baked(talk("oneside", 1, 1, 0), VoiceCleanChains.MIC)[0];
        assertTrue("sides that cancel out: " + against + " against " + plain, Math.abs(against - plain) < 0.5);
        double spread = baked(talk("spread", 1, Math.sqrt(0.5), Math.sqrt(0.5)), VoiceCleanChains.MIC)[0];      // the same sound, on both sides
        assertTrue("one side only: " + one + " against " + spread, Math.abs(one - spread) < 0.5);
    }

    @Test public void itsTranscriptHearsItToo() throws Exception {
        TranscriptionEngine engine = new TranscriptionEngine(app);
        Method m = TranscriptionEngine.class.getDeclaredMethod("extractPcm", Uri.class, long.class, long.class, TranscriptionEngine.Callback.class);
        m.setAccessible(true);
        TranscriptionEngine.Callback nobody = (TranscriptionEngine.Callback) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{TranscriptionEngine.Callback.class}, (p, how, a) -> null);
        double[] db = new double[2];
        for (int k = 0; k < 2; k++) {
            File pcm = (File) m.invoke(engine, Uri.fromFile(talk("said" + k, 1, 1, k == 0 ? 1 : -1)), 0L, SECONDS * 1000L, nobody);
            assertNotNull(pcm);
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(pcm.toPath())).order(ByteOrder.LITTLE_ENDIAN);
            pcm.delete();
            double e = 0;
            int n = 0;
            for (; b.remaining() >= 2; n++) { double v = b.getShort() / 32768.0; e += v * v; }
            db[k] = 10 * Math.log10(e / Math.max(1, n) + 1e-12);
        }
        assertTrue("words from " + db[1] + " dB where " + db[0] + " is right", Math.abs(db[0] - db[1]) < 0.5);
    }
}
