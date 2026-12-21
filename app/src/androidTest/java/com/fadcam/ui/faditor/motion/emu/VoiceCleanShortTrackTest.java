package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.VoiceCleanChains;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * "Remove noise" on a clip whose sound stops before the clip ends (owner's Note 20, 12-21: a 54-minute screen
 * recording with 19 s less sound than picture ran DeepFilterNet for 9 minutes, then failed "no valid file").
 * A 6 s TEST sound baked as a 9 s clip, through the app's own cache, FFmpeg build and noise model: the bake must
 * finish and run to the clip's end, the missing 3 s as silence.
 *
 * <p>Before the fix the cache refused the 6 s file (no result at all).</p>
 *
 * <p>Phones only (phone queue entries 1243/1244): the cloud emulator cannot run the app's FFmpeg. Its arm64 library
 * dies with SIGILL under the emulator's ARM translation (run 50875339882), and an x86_64 build has no FFmpeg that starts
 * (run 50875281713 rerun, 12-21). The same span maths is tested on the PC with real FFmpeg in CleanAudioAlignTest.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class VoiceCleanShortTrackTest {
    private static final int RATE = 48000;

    @Test public void aClipWithLessSoundThanPictureStillCleansUp() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File wav = new File(app.getCacheDir(), "TEST_voiceclean_short.wav");
        writeVoiceLike(wav, 6000);
        File projectDir = new File(app.getCacheDir(), "TEST_voiceclean_project");
        projectDir.mkdirs();
        File[] old = projectDir.listFiles();
        if (old != null) for (File f : old) f.delete();

        BakedAudioCache cache = new BakedAudioCache(app);
        String[] error = new String[1];
        long t0 = System.nanoTime();
        BakedAudioCache.Result r = cache.bakeSync(projectDir,
                new BakedAudioCache.Request(Uri.fromFile(wav), 0, 9000, VoiceCleanChains.NOISE), null, error);
        long tookMs = (System.nanoTime() - t0) / 1_000_000;
        MotionEmu.log("voiceclean short: result=" + (r != null ? r.bakedFile.getName() : null)
                + " error=" + error[0] + " took " + tookMs + " ms");
        assertNotNull("the bake of a 9 s clip with 6 s of sound finished (error: " + error[0] + ")", r);

        long ms = durationMs(r.bakedFile);
        MotionEmu.log("voiceclean short: baked file " + ms + " ms for a 9000 ms clip");
        assertTrue("the cleaned sound runs to the clip's end, the missing 3 s as silence (" + ms + " ms of 9000)",
                Math.abs(ms - 9000) <= 120);
        wav.delete();
    }

    private static long durationMs(File f) throws Exception {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getPath());
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? -1 : Long.parseLong(d);
        } finally {
            m.release();
        }
    }

    /** Hiss plus a wobbling 200-600 Hz tone in bursts: something for the noise model to keep and something to remove. */
    private static void writeVoiceLike(File out, long durMs) throws Exception {
        int n = (int) (durMs * RATE / 1000);
        Random rnd = new Random(5);
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes("US-ASCII")).putInt(n * 2);
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double f = 400 + 200 * Math.sin(2 * Math.PI * 3 * t);
            phase += 2 * Math.PI * f / RATE;
            double on = ((int) (t * 2)) % 2 == 0 ? 1 : 0;
            double v = on * 9000 * Math.sin(phase) + rnd.nextGaussian() * 900;
            b.putShort((short) Math.max(-32768, Math.min(32767, v)));
        }
        try (FileOutputStream o = new FileOutputStream(out)) { o.write(b.array()); }
    }
}
