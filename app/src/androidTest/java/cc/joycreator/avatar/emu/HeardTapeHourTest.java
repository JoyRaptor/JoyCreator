package cc.joycreator.avatar.emu;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileWriter;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

/**
 * An hour of sound through an echo, the voice clean-up and an EQ of eight bands: what is in sight comes first, a knob that is moved
 * is followed in steps, the rest comes behind, and off and on again need no reading. Without a screen; the times are told, not judged.
 */
@RunWith(AndroidJUnit4.class)
public final class HeardTapeHourTest {
    private static final int RATE = 44100;
    private final Context app = Emu.ins().getTargetContext();
    private final File out = Emu.dir("sound-walk/heard-tape-hour");

    private void say(String line) throws Exception {
        Log.i(Emu.TAG, line);
        try (FileWriter w = new FileWriter(new File(out, "measured.txt"), true)) { w.write(line + "\n"); }
    }

    private static <T> T ui(Callable<T> c) throws Exception { return SoundWalkRig.ui(c); }

    private BandedTimelineWaveformCache cache;
    private AudioClip clip;

    /** As the timeline draws it: where one looks (8 s at minute 30), then what there is. */
    private Shaped[] draw() throws Exception {
        return ui(() -> {
            cache.look(clip, 0, 3_600_000, 0, 3_600_000, 1_800_000, 1_808_000);
            Shaped plain = cache.get(clip);
            return new Shaped[]{plain, cache.heard(clip, plain)};
        });
    }

    private long until(Predicate<Shaped[]> p, long most) throws Exception {
        long t = SystemClock.elapsedRealtime();
        while (!p.test(draw())) {
            if (SystemClock.elapsedRealtime() - t > most) return -1;
            Emu.sleep(16);
        }
        return SystemClock.elapsedRealtime() - t;
    }

    @Test public void hour() throws Exception {
        File hour = hourOfSound();
        TapeWaveformStyle style = new TapeWaveformStyle();
        cache = ui(() -> new BandedTimelineWaveformCache(app, style, () -> { }));
        clip = new AudioClip(Uri.fromFile(hour), 3_600_000);
        clip.setOutPointMs(3_600_000);
        long[] look = {1_800_000, 1_808_000};
        long t = until(s -> s[0] != null && (s[0].raw.growing == null || s[0].raw.growing.has(look)), 60_000);
        say("MEASURED  the recording's own 8 s in sight after " + t + " ms");
        boolean slow = t < 0 || t > 6000;
        if (!slow) say("MEASURED  the recording's own whole after " + until(s -> s[0].raw.growing == null, 400_000) + " ms more");
        Shaped[] none = draw();
        Assert.assertSame("no card, no second tape", none[0], none[1]);

        AudioFxCard echo = ui(() -> {
            clip.setVoiceFxEnabled(true);
            AudioFxCard e = clip.getOrCreateAudioFx().add(AudioFxTypes.ECHO), q = clip.getOrCreateAudioFx().add(AudioFxTypes.EQ);
            for (int i = 0; i < EqBand.MAX; i++) new EqBand(EqBand.PEAK, true, 80 * Math.pow(2, i), i % 2 == 0 ? 6 : -6, 1).to(q, i);
            return e;
        });
        t = until(s -> s[1] != s[0] && (s[1].raw.growing == null || s[1].raw.growing.has(look)), 120_000);
        say("MEASURED  heard through all three: 8 s in sight after " + t + " ms");
        Assert.assertTrue("what is in sight is there", t >= 0);
        Assert.assertNotNull("and the rest is not yet", draw()[1].raw.growing);

        // A finger on a knob for four seconds.
        int steps = 0;
        long last = draw()[1].serial, end = SystemClock.elapsedRealtime() + 4000;
        for (int i = 0; SystemClock.elapsedRealtime() < end; i++) {
            float mix = 0.2f + 0.5f * (i % 100) / 100f;
            ui(() -> { echo.set("mix", mix); return null; });
            long now = draw()[1].serial;
            if (now != last) steps++;
            last = now;
            Emu.sleep(16);
        }
        ui(() -> { echo.set("mix", 0.61f); return null; });
        long[] serial = {draw()[1].serial};
        Emu.sleep(50);
        t = until(s -> s[1].serial != serial[0] && s[1].raw.growing != null && s[1].raw.growing.has(look), 60_000);
        say("MEASURED  a knob moved for 4 s: " + steps + " steps, and right again " + t + " ms after the finger was lifted");
        Assert.assertTrue("the tape follows a moving knob", slow || steps >= 2);
        Assert.assertTrue("and has its last word", t >= 0);
        if (slow) ui(() -> { cache.shutdown(); return null; });
        Assume.assumeTrue("SKIPPED: a slow machine; the whole hour would take too long", !slow);

        t = until(s -> s[1] != s[0] && s[1].raw.growing == null, 500_000);
        say(String.format(Locale.US, "MEASURED  the whole hour heard %.1f s after that", t / 1000.0));
        Assert.assertTrue("all of it is read behind", t >= 0);
        Shaped on = draw()[1];
        boolean[] same = ui(() -> {
            all(false);
            Shaped plain = cache.get(clip);
            boolean dry = cache.heard(clip, plain) == plain;
            all(true);
            return new boolean[]{dry, cache.heard(clip, plain) == on};
        });
        Assert.assertTrue("all off shows the recording's own", same[0]);
        Assert.assertTrue("on again the same tape, at once", same[1]);

        // Another reader, as after the project was closed: from the disk.
        Emu.sleep(8000);
        ui(() -> { cache.shutdown(); return null; });
        cache = ui(() -> new BandedTimelineWaveformCache(app, style, () -> { }));
        until(s -> s[0] != null && s[0].raw.growing == null, 60_000);
        t = until(s -> s[1] != s[0] && s[1].raw.growing == null, 30_000);
        say("MEASURED  opened again: the whole heard hour from the disk after " + t + " ms");
        Assert.assertTrue("it was kept", t >= 0);
        Assert.assertArrayEquals("the same bands", on.raw.rms[1], draw()[1].raw.rms[1], 0);
        ui(() -> { cache.shutdown(); return null; });
        if (!hour.delete()) say("INFO  the hour stays");
    }

    private void all(boolean on) {
        clip.getAudioFx().setEnabled(0, on);
        clip.getAudioFx().setEnabled(1, on);
        clip.setVoiceFxEnabled(on);
    }

    /** An hour of AAC on two sides: one minute of chords and beats is made and laid down sixty times. */
    private File hourOfSound() throws Exception {
        List<byte[]> packets = new ArrayList<>();
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        MediaFormat made = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        java.util.Random noise = new java.util.Random(7);
        long n = 0, end = 60L * RATE;
        for (boolean told = false, over = false; !over; ) {
            int in = told ? -1 : enc.dequeueInputBuffer(5000);
            if (in >= 0) {
                ByteBuffer b = enc.getInputBuffer(in);
                b.clear();
                long at = n;
                while (n < end && b.remaining() >= 4 && n - at < 1024) {
                    double s = n / (double) RATE, beat = Math.exp(-8 * (s * 2 % 1));
                    double v = 7000 * Math.sin(2 * Math.PI * 220 * s) + 5000 * Math.sin(2 * Math.PI * 1320 * s) + 9000 * beat * Math.sin(2 * Math.PI * 70 * s);
                    double h = 5000 * beat * noise.nextGaussian();
                    b.putShort((short) Math.max(-32768, Math.min(32767, v + h))).putShort((short) Math.max(-32768, Math.min(32767, v - h)));
                    n++;
                }
                told = n >= end;
                enc.queueInputBuffer(in, 0, (int) (n - at) * 4, at * 1_000_000L / RATE, told ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
            }
            int o = enc.dequeueOutputBuffer(info, 5000);
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) made = enc.getOutputFormat();
            if (o < 0) continue;
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                byte[] a = new byte[info.size];
                ByteBuffer b = enc.getOutputBuffer(o);
                b.position(info.offset);
                b.get(a);
                packets.add(a);
            }
            over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            enc.releaseOutputBuffer(o, false);
        }
        enc.stop();
        enc.release();
        File to = new File(app.getFilesDir(), "TEST_heard_hour.m4a");
        MediaMuxer m = new MediaMuxer(to.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = m.addTrack(made);
        m.start();
        for (long k = 0, all = 3600L * RATE / 1024; k < all; k++) {
            byte[] a = packets.get((int) (k % packets.size()));
            info.set(0, a.length, k * 1024 * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            m.writeSampleData(track, ByteBuffer.wrap(a), info);
        }
        m.stop();
        m.release();
        return to;
    }
}
