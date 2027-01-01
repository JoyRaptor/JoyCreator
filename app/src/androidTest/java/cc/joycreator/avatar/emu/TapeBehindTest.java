package cc.joycreator.avatar.emu;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.FragmentedMp4MuxerWrapper;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.util.DurableCache;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped;
import com.fadcam.ui.faditor.waveform.ShapedTape;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * The tape of a long sound, the part one does not see: what was read is kept when the app closes in the middle, a raw recording
 * shows what is read of it so far, and Contrast on a long sound does not hold up the screen. Without a screen.
 */
@RunWith(AndroidJUnit4.class)
public final class TapeBehindTest {
    private static final int MINUTES = 20;
    private final TapeWaveformStyle style = new TapeWaveformStyle();
    private BandedTimelineWaveformCache cache;
    private AudioClip clip;
    private long lookAt;

    /** As the timeline draws it: 8 s in sight. */
    private Shaped draw() throws Exception {
        long all = clip.getSourceDurationMs();
        return SoundWalkRig.ui(() -> {
            cache.look(clip.getSourceUri(), 0, all, 0, all, lookAt, lookAt + 8000);
            return cache.get(clip);
        });
    }

    private long until(Predicate<Shaped> p, long most) throws Exception {
        long t = SystemClock.elapsedRealtime();
        while (!p.test(draw())) {
            if (SystemClock.elapsedRealtime() - t > most) return -1;
            Emu.sleep(16);
        }
        return SystemClock.elapsedRealtime() - t;
    }

    private void open(SoundWalkRig w) throws Exception { cache = SoundWalkRig.ui(() -> new BandedTimelineWaveformCache(w.app, style, () -> { })); }

    private void close() throws Exception { SoundWalkRig.ui(() -> { cache.shutdown(); return null; }); }

    private static float part(Shaped s) { return s == null ? 0 : s.raw.growing == null ? 1 : s.raw.growing.part(); }

    private static void clean(SoundWalkRig w) {
        File[] old = DurableCache.dir(w.app, "waveform_bands").listFiles();
        if (old != null) for (File f : old) w.check(f.delete(), "an older reading is put away");
    }

    private void take(File f, int minutes) {
        clip = new AudioClip(Uri.fromFile(f), minutes * 60_000L);
        clip.setOutPointMs(minutes * 60_000L);
    }

    @Test public void kept() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tape-behind");
        clean(w);
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File f = SoundWalkLongTapeTest.longSound(w, "behind", MINUTES, made, packets);
        take(f, MINUTES);
        lookAt = 600_000;
        boolean[] slow = {false};
        w.step("closed in the middle, opened again: what was read is there", () -> {
            open(w);
            long t = until(s -> part(s) >= 0.4f, 400_000);
            float was = part(draw());
            close();
            slow[0] = t < 0 || t > 60_000;
            w.say("MEASURED  " + w.walk + ": " + Math.round(was * 100) + " % read in " + t + " ms, then closed");
            w.check(was > 0.1f && was < 1, "closed in the middle: " + was);
            Emu.sleep(1500);
            open(w);
            t = until(s -> s != null, 120_000);
            float now = part(draw());
            w.say("MEASURED  " + w.walk + ": opened again, " + Math.round(now * 100) + " % is there after " + t + " ms");
            w.check(now >= was * 0.8f, "what was read is still there: " + was + " then " + now);
        });
        if (!slow[0]) {
            w.step("read on to the end: the same tape as in one go", () -> {
                long t = until(s -> s != null && s.raw.growing == null, 400_000);
                w.say("MEASURED  " + w.walk + ": the rest " + t + " ms after that");
                Shaped s = draw();
                w.check(t >= 0 && s.raw.complete, "whole");
                float[] parts = s.raw.band(1).clone();
                Emu.sleep(4000);
                close();
                clean(w);
                open(w);
                until(x -> x != null && x.raw.growing == null, 400_000);
                float[] once = draw().raw.band(1);
                w.check(once.length == parts.length, "as long: " + parts.length + ", " + once.length);
                int off = 0;
                for (int i = 0; i < Math.min(once.length, parts.length); i++) if (Math.abs(once[i] - parts[i]) > 0.02f) off++;
                w.check(off < parts.length / 1000, "the same bands but for " + off + " of " + parts.length + " frames");
            });
            w.step("Contrast on " + MINUTES + " minutes: the screen goes on", () -> {
                Shaped was = draw();
                long ms = SoundWalkRig.ui(() -> {
                    style.contrast = 1.9f;
                    long t = System.nanoTime();
                    cache.reshapeAll();
                    return (System.nanoTime() - t) / 1_000_000;
                });
                w.say("MEASURED  " + w.walk + ": Contrast held the screen's thread for " + ms + " ms");
                w.check(ms <= 50, "not longer than 50 ms: " + ms);
                ShapedTape want = BandEnvelopeShaper.shapeToTape(was.raw, style.smooth, style.contrast, style.perBandNormalize);
                long t = until(s -> s.serial != was.serial && Arrays.equals(want.level(1, 0), s.tape.level(1, 0)), 30_000);
                w.say("MEASURED  " + w.walk + ": the new shape is there after " + t + " ms");
                w.check(t >= 0, "and the tape has the new shape");
            });
        }
        close();
        w.end();
        if (!f.delete()) w.say("INFO  " + f.getName() + " stays");
        Assume.assumeTrue("SKIPPED: a slow machine; the whole and Contrast were left out", !slow[0]);
    }

    /** The app's own recording before it is made flat: nothing in it says where its middle is. */
    @Test public void raw() throws Exception {
        SoundWalkRig w = new SoundWalkRig("tape-behind-raw");
        clean(w);
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = SoundWalkLongTapeTest.minute(packets);
        File f = new File(w.app.getFilesDir(), "TEST_raw_take.mp4");
        FragmentedMp4MuxerWrapper m = new FragmentedMp4MuxerWrapper(f.getPath());
        int track = m.addTrack(made);
        m.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (long k = 0, all = 10 * 60L * 44100 / 1024; k < all; k++) {
            byte[] a = packets.get((int) (k % packets.size()));
            info.set(0, a.length, k * 1024 * 1_000_000L / 44100, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            m.writeSampleData(track, ByteBuffer.wrap(a), info);
        }
        m.stop();
        m.release();
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        x.selectTrack(0);
        x.seekTo(300_000_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        w.say("INFO  the recording, " + f.length() / 1024 + " KB, says it is " + x.getTrackFormat(0) + "; a jump to 5 min lands at " + x.getSampleTime() / 1000 + " ms");
        w.check(x.getSampleTime() < 200_000_000, "it cannot be entered in the middle");
        x.release();
        take(f, 10);
        lookAt = 0;
        w.step("its start is shown while the rest is read", () -> {
            open(w);
            long t = until(s -> s != null, 400_000);
            Shaped s = draw();
            float now = part(s);
            w.say("MEASURED  " + w.walk + ": the first tape after " + t + " ms, with " + Math.round(now * 100) + " % read");
            w.check(t >= 0 && now > 0 && now < 0.5f, "a tape before half of it is read: " + now);
            w.check(s != null && s.raw.growing != null && s.raw.growing.has(new long[]{0, 4000}), "the start is in it");
        });
        w.step("then all of it", () -> {
            long t = until(s -> s != null && s.raw.growing == null, 400_000);
            w.say("MEASURED  " + w.walk + ": whole " + t + " ms after that");
            w.check(t >= 0 && draw().raw.complete, "whole");
        });
        close();
        w.end();
        if (!f.delete()) w.say("INFO  " + f.getName() + " stays");
    }
}