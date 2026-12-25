package cc.joycreator.ffmpegplan;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.ui.faditor.audio.BakedAudioCache;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The sounds of tools/jvm-harness/CleanAudioAlignTest, through the app's own bake commands and the phone's ffmpeg:
 * does its AAC encoder finish? (ffmpeg 9.1 on a PC hung on one of them.) Each encode has a time limit; nothing plays.
 */
@RunWith(AndroidJUnit4.class)
public final class AacHangTest {
    private static final long LIMIT_S = 90;
    private final List<String> bad = new ArrayList<>();

    @Test public void theSuitesSoundsEncode() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir = new File(app.getCacheDir(), "TEST-aac");
        dir.mkdirs();
        Method chainOf = BakedAudioCache.class.getDeclaredMethod("singlePassChain", String.class);
        chainOf.setAccessible(true);
        Method bake = BakedAudioCache.class.getDeclaredMethod("bakeCommand",
                String.class, BakedAudioCache.Request.class, String.class, File.class);
        bake.setAccessible(true);
        try {
            for (int rate : new int[]{48000, 44100}) {
                File src = new File(dir, "src-" + rate + ".wav");
                source(src, rate, 16);
                run("plain " + rate, "-i \"" + src + "\" -c:a aac -b:a 192k -f mp4 \"" + new File(dir, "p" + rate + ".m4a") + "\"");
                long[][] spans = rate == 48000
                        ? new long[][]{{0, 14000}, {2000, 14000}, {8000, 14000}, {0, 20000}, {8000, 20000}}
                        : new long[][]{{0, 14000}, {2000, 14000}, {8000, 14000}};
                for (String chain : new String[]{"afftdn", "fix"}) {
                    for (long[] s : spans) {
                        String name = chain + " " + rate + " " + s[0] + "-" + s[1];
                        File out = new File(dir, name.replace(' ', '_') + ".m4a");
                        BakedAudioCache.Request r = new BakedAudioCache.Request(Uri.fromFile(src), s[0], s[1], chain);
                        run(name, (String) bake.invoke(null, src.getAbsolutePath(), r, chainOf.invoke(null, chain), out));
                    }
                }
            }
        } finally {
            File[] all = dir.listFiles();
            if (all != null) for (File f : all) f.delete();
            dir.delete();
        }
        assertTrue("did not finish well: " + bad, bad.isEmpty());
    }

    private void run(String name, String cmd) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        long from = System.currentTimeMillis();
        FFmpegSession s = FFmpegKit.executeAsync("-y " + cmd, x -> done.countDown());
        if (!done.await(LIMIT_S, TimeUnit.SECONDS)) {
            FFmpegKit.cancel(s.getSessionId());
            bad.add(name + " HANGS");
            Log.i("OwedLook", "FAIL  aac " + name + ": not finished after " + LIMIT_S + " s");
            return;
        }
        boolean ok = ReturnCode.isSuccess(s.getReturnCode());
        if (!ok) bad.add(name + " error");
        Log.i("OwedLook", (ok ? "PASS  aac " : "FAIL  aac ") + name + ": " + (System.currentTimeMillis() - from) + " ms");
    }

    /** CleanAudioAlignTest.writeSource: a noise floor and 400 ms 1 kHz bursts. */
    private static void source(File f, int rate, int seconds) throws Exception {
        Random rnd = new Random(7);
        int n = rate * seconds;
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            double tMs = i * 1000.0 / rate, v = rnd.nextGaussian() * 300;
            for (long o : new long[]{3000, 9000, 12500}) {
                if (tMs >= o && tMs < o + 400) v += 12000 * Math.sin(2 * Math.PI * 1000 * (i - o * rate / 1000.0) / rate);
            }
            int x = (int) Math.max(-32768, Math.min(32767, v));
            pcm[2 * i] = (byte) x;
            pcm[2 * i + 1] = (byte) (x >> 8);
        }
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(f))) {
            out.writeBytes("RIFF"); out.writeInt(Integer.reverseBytes(36 + pcm.length));
            out.writeBytes("WAVEfmt "); out.writeInt(Integer.reverseBytes(16));
            out.writeShort(Short.reverseBytes((short) 1)); out.writeShort(Short.reverseBytes((short) 1));
            out.writeInt(Integer.reverseBytes(rate)); out.writeInt(Integer.reverseBytes(rate * 2));
            out.writeShort(Short.reverseBytes((short) 2)); out.writeShort(Short.reverseBytes((short) 16));
            out.writeBytes("data"); out.writeInt(Integer.reverseBytes(pcm.length)); out.write(pcm);
        }
    }
}
