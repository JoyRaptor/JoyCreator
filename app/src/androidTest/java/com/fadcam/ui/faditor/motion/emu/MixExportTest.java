package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AUD-mix (12-25), Studio's real exporter with a project of sounds, only through what the exporter had before the fixes, so
 * that the same class runs on the older code, where each fails: a phone call in front of a song took the treble out of the
 * song, a 7.1 sound stopped the export, after two sounds that touch over a dissolve the lane stayed late, and a group's own
 * mix stayed on the phone.
 */
@RunWith(AndroidJUnit4.class)
public final class MixExportTest {

    /** Lane one is an 8 kHz call, lane two a 44.1 kHz song with a note at 10 kHz: the note is still there, as loud. */
    @Test public void aCallInFrontLeavesTheSongItsTreble() throws Exception {
        FaditorProject p = new FaditorProject("mix-call");
        lane(p, "call", wav("call", 8000, 1, 3000, (t, c) -> 0.2 * Math.sin(2 * Math.PI * 300 * t)), 0, 3000);
        lane(p, "song", wav("song", 44_100, 2, 3000, (t, c) -> 0.3 * Math.sin(2 * Math.PI * 10_000 * t)), 0, 3000);
        Sound s = export(p);
        double db = 20 * Math.log10(s.tone(0, 10_000, 1000, 2000) / 0.3), low = 20 * Math.log10(s.tone(0, 300, 1000, 2000) / 0.2);
        MotionEmu.log("mix call: 10 kHz " + db + " dB, the call " + low + " dB");
        assertTrue("the song's note at 10 kHz is as loud as it was: " + db + " dB", Math.abs(db) < 1);
        assertTrue("and so is the call: " + low + " dB", Math.abs(low) < 1);
    }

    /** Eight channels, each with a note of its own: all are heard, each on its side. */
    @Test public void aSoundIn7Point1IsExported() throws Exception {
        double[] hz = {400, 500, 600, 700, 800, 900, 1000, 1100};
        FaditorProject p = new FaditorProject("mix-71");
        lane(p, "a", wav("71", 48_000, 8, 2000, (t, c) -> 0.1 * Math.sin(2 * Math.PI * hz[c] * t)), 0, 2000);
        Sound s = export(p);
        StringBuilder all = new StringBuilder();
        boolean right = true;
        double[][] want = {{1, 0}, {0, 1}, {0.707, 0.707}, {0.5, 0.5}, {0.5, 0}, {0, 0.5}, {0.5, 0}, {0, 0.5}};
        for (int c = 0; c < 8; c++) {
            double l = s.tone(0, hz[c], 500, 1500) / 0.1, r = s.tone(1, hz[c], 500, 1500) / 0.1;
            all.append(String.format(Locale.US, " %.0f Hz %.2f/%.2f", hz[c], l, r));
            right &= Math.abs(l - want[c][0]) < 0.06 && Math.abs(r - want[c][1]) < 0.06;
        }
        MotionEmu.log("mix 7.1:" + all);
        assertTrue("every channel is heard on its side:" + all, right);
    }

    /**
     * Two pictures with a 1 s dissolve that do not overlap on the timeline (an older project): the file is 1 s shorter, two
     * sounds that touch meet over the dissolve, and the click after the pause is where its picture is.
     */
    @Test public void aLaneIsInStepAgainAfterAPause() throws Exception {
        File png = new File(cache(), "TEST_mix.png");
        try (FileOutputStream o = new FileOutputStream(png)) {
            Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        FaditorProject p = new FaditorProject("mix-pause");
        Timeline tl = p.getTimeline();
        tl.setClipsOverlapAtTransitions(false);
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(png), 4000);
            c.setImageClip(true);
            tl.addClip(c);
        }
        tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 1000, 0));
        File quiet = wav("quiet", 48_000, 1, 8000, (t, c) -> 0);
        lane(p, "v", quiet, 0, 4500);
        lane(p, "v", quiet, 4500, 1500);
        lane(p, "v", click(), 7000, 1000);
        List<Long> at = export(p).clicks();
        MotionEmu.log("mix pause: click at " + at + ", due at 6000");
        assertEquals("one click: " + at, 1, at.size());
        assertTrue("the click is where its picture is, 6.0 s: " + at, Math.abs(at.get(0) - 6000) <= 25);
    }

    /** A lane by itself and one in a group with an effect: both clicks in their places, and no earlier mix is left on the phone. */
    @Test public void aGroupWithAnEffectIsInStep() throws Exception {
        File old = new File(cache(), "faditor_export/group-submix-TEST_old.m4a");
        old.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(old)) { o.write(new byte[1000]); }
        FaditorProject p = new FaditorProject("mix-group");
        lane(p, "plain", click(), 1000, 1000);
        lane(p, "grouped", click(), 3000, 1000);
        AudioGroup g = p.getTimeline().getAudioGroups().add("TEST group");
        p.getTimeline().getAudioGroups().route(AudioGroups.laneSource("grouped"), g.id);
        new EqBand(EqBand.PEAK, true, 200, 3, 1).to(g.getAudioFx().add(AudioFxTypes.EQ), 0);
        List<Long> at = export(p).clicks();
        MotionEmu.log("mix group: clicks at " + at);
        assertEquals("two clicks: " + at, 2, at.size());
        assertTrue("both in their places: " + at, Math.abs(at.get(0) - 1000) <= 15 && Math.abs(at.get(1) - 3000) <= 15);
        assertTrue("an old group's mix is taken away", !old.exists());
    }

    // ── tools ──

    private interface Wave { double at(double seconds, int channel); }

    private static File cache() { return MotionEmu.ins().getTargetContext().getCacheDir(); }

    private static void lane(FaditorProject p, String lane, File f, long at, long ms) {
        AudioClip a = new AudioClip(Uri.fromFile(f), 8000);
        a.setInPointMs(0);
        a.setOutPointMs(ms);
        a.setOffsetMs(at);
        a.setLayerId(lane);
        p.getTimeline().addAudioClip(a, false);
    }

    private static File click() throws Exception {
        return wav("click", 48_000, 1, 1000, (t, c) -> t < 0.04 ? 0.6 * Math.sin(2 * Math.PI * 1000 * t) : 0);
    }

    private static File wav(String name, int rate, int channels, int ms, Wave w) throws Exception {
        int n = (int) ((long) rate * ms / 1000), size = n * channels * 2;
        ByteBuffer b = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + size).put("WAVEfmt ".getBytes("US-ASCII")).putInt(16);
        b.putShort((short) 1).putShort((short) channels).putInt(rate).putInt(rate * channels * 2);
        b.putShort((short) (channels * 2)).putShort((short) 16).put("data".getBytes("US-ASCII")).putInt(size);
        for (int i = 0; i < n; i++) {
            for (int c = 0; c < channels; c++) b.putShort((short) Math.round(32767 * w.at((double) i / rate, c)));
        }
        File f = new File(cache(), "TEST_mix_" + name + ".wav");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }

    private static Sound export(FaditorProject p) throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File f = SoundSpeedExportTest.export(app, p, p.getName());
        try {
            return new Sound(f);
        } finally {
            f.delete();
        }
    }

    /** What the file plays. */
    private static final class Sound {
        final int rate, channels;
        final short[] x;

        Sound(File f) throws Exception {
            MediaExtractor ex = new MediaExtractor();
            ex.setDataSource(f.getAbsolutePath());
            MediaFormat fmt = ex.getTrackFormat(0);
            ex.selectTrack(0);
            MediaCodec dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean said = false;
            while ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                int in = said ? -1 : dec.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    int size = ex.readSampleData(dec.getInputBuffer(in), 0);
                    said = size < 0;
                    dec.queueInputBuffer(in, 0, Math.max(0, size), said ? 0 : ex.getSampleTime(), said ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!said) ex.advance();
                }
                int out = dec.dequeueOutputBuffer(info, 10_000);
                if (out < 0) { info.flags = 0; continue; }
                byte[] part = new byte[info.size];
                ByteBuffer b = dec.getOutputBuffer(out);
                b.position(info.offset);
                b.get(part);
                all.write(part);
                dec.releaseOutputBuffer(out, false);
            }
            dec.release();
            ex.release();
            x = new short[all.size() / 2];
            ByteBuffer.wrap(all.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer().get(x);
        }

        /** How loud a note is on one side, 1 = full. */
        double tone(int channel, double hz, int fromMs, int toMs) {
            double a = 0, b = 0;
            int from = rate / 1000 * fromMs, to = Math.min(x.length / channels, rate / 1000 * toMs);
            for (int i = from; i < to; i++) {
                double v = x[i * channels + channel] / 32768.0, w = 2 * Math.PI * hz * i / rate;
                a += v * Math.sin(w);
                b += v * Math.cos(w);
            }
            return 2 * Math.hypot(a, b) / Math.max(1, to - from);
        }

        /** Where clicks begin, in ms. */
        List<Long> clicks() {
            List<Long> at = new ArrayList<>();
            int win = rate / 500 * channels;   // 2 ms
            long heard = -1000;
            for (int w = 0; (w + 1) * win <= x.length; w++) {
                double e = 0;
                for (int i = w * win; i < (w + 1) * win; i++) e += (double) x[i] * x[i];
                if (Math.sqrt(e / win) < 2000) continue;
                if (w * 2L - heard > 100) at.add(w * 2L);
                heard = w * 2L;
            }
            return at;
        }
    }
}
