package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * STATE: the tape of a sound of an hour is there where one looks long before the whole hour is read, by finger and by what the
 * screen shows. "song" is a file of 60 minutes and "hum" one of 180; both sound for half of every second.
 *
 * <p>Said in measured.txt: how long to the first tape in sight, how long to the whole, and the longest the screen stood still.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkLongTapeTest {
    private static final int MINUTES = 60, MORE = 180, RATE = 44100;
    /** The screen may not stand still for longer than this while a sound is read (the cloud's emulator is slow by itself). */
    private static final long STILL_MS = 1500;

    @Test public void hour() throws Exception {
        SoundWalkRig w = new SoundWalkRig("long-tape");
        File kept = com.fadcam.ui.faditor.util.DurableCache.dir(w.app, "waveform_bands");
        File[] old = kept.listFiles();
        if (old != null) for (File f : old) w.check(f.delete(), "an older reading is put away");
        List<byte[]> packets = new ArrayList<>();
        MediaFormat made = minute(packets);
        File song = longSound(w, "song", MINUTES, made, packets), hum = longSound(w, "hum", MORE, made, packets);
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) {
            c.setSourceUri(Uri.fromFile("song".equals(c.getLabel()) ? song : hum));
            long ms = ("song".equals(c.getLabel()) ? MINUTES : MORE) * 60_000L;
            c.setSourceDurationMs(ms);
            c.setInPointMs(0);
            c.setOutPointMs(ms);
        }
        Watch opening = new Watch(w, "song");
        opening.start();
        w.open(p);
        w.step("opened at the start: the tape is in sight before the hour is read", () -> {
            opening.seen(180_000);
            w.shot("opened");
            w.check(opening.early, "the tape at the start came " + opening.told());
        });
        w.step("a second long sound on its own lane: the same", () -> {
            w.pick(w.sound("hum"));
            Watch second = new Watch(w, "hum");
            second.start();
            second.seen(300_000);
            second.done();
            w.shot("the-second");
            w.check(second.early, "the second sound's tape came " + second.told());
        });
        w.step("a jump to minute 100: the tape is there before all is read", () -> {
            goTo(w, 100);
            Watch there = new Watch(w, "hum");
            there.start();
            there.seen(300_000);
            there.done();
            w.shot("minute-100");
            w.check(there.early, "the tape at minute 100 came " + there.told());
        });
        w.step("then all of it", () -> {
            long from = SystemClock.uptimeMillis();
            while ((reading(w, "song") || reading(w, "hum")) && SystemClock.uptimeMillis() - from < 900_000) Emu.sleep(250);
            w.check(!reading(w, "song") && !reading(w, "hum"), "both are read to the end");
            w.say("MEASURED  " + w.walk + ": both whole " + (SystemClock.uptimeMillis() - opening.from) + " ms after the first was begun, "
                    + (SystemClock.uptimeMillis() - from) + " ms after the walk had seen the second");
            for (int minute : new int[]{0, 13, 40, 59}) {
                goTo(w, minute);
                w.pick(w.sound("song"));
                Emu.sleep(1500);
                w.shot("whole-minute-" + minute);
                w.check(tape(w, "song"), "a tape at minute " + minute);
            }
        });
        opening.done();
        w.step("the screen went on", () -> {
            w.say("MEASURED  " + w.walk + ": the screen stood still for " + opening.still + " ms at the longest");
            w.check(opening.still <= STILL_MS, "never longer than " + STILL_MS + " ms: " + opening.still);
        });
        w.step("left and opened again: kept", () -> {
            Watch again = new Watch(w, "song");
            w.leaveAndReopen();
            again.start();
            again.seen(30_000);
            again.done();
            w.shot("again");
            w.check(again.first >= 0 && !reading(w, "song"), "the tape is there and nothing is read again: " + again.told());
        });
        w.end();
        for (File f : new File[]{song, hum}) if (!f.delete()) w.say("INFO  " + f.getName() + " stays");
    }

    // ── what is watched ─────────────────────────────────────────────────────────────────────────────────────────

    /** Looks at a sound's bar beside the playhead again and again, and at how long the screen keeps one waiting. */
    private static final class Watch extends Thread {
        final SoundWalkRig w;
        final String label;
        volatile long from = -1, first = -1, whole = -1, still;
        volatile boolean early, over;

        Watch(SoundWalkRig w, String label) {
            this.w = w;
            this.label = label;
            setDaemon(true);
        }

        @Override public void run() {
            long shown = 0;
            while (!over) {
                try {
                    if (w.a == null || SoundWalkRig.get(w.a, "editorTimeline") == null || SoundWalkRig.get(w.a, "project") == null) { Emu.sleep(50); continue; }
                    if (shown == 0) shown = SystemClock.uptimeMillis();
                    long t = SystemClock.uptimeMillis();
                    boolean reads = reading(w, label);
                    long waited = SystemClock.uptimeMillis() - t;
                    if (whole < 0 && from >= 0 && first >= 0 && !reads) {
                        whole = t;
                        w.say("MEASURED  " + w.walk + ": " + label + " whole " + (whole - from) + " ms after it was looked for");
                    }
                    if (t - shown > 6000) still = Math.max(still, waited);   // the editor builds itself before that
                    if (from < 0) from = t;
                    if (first < 0 && tape(w, label)) {
                        early = reads && reading(w, label);
                        first = SystemClock.uptimeMillis();
                        w.say("MEASURED  " + w.walk + ": " + label + "'s tape in sight " + told());
                    }
                } catch (Throwable e) {
                    w.say("INFO  not to be seen now: " + e);
                }
                Emu.sleep(150);
            }
        }

        void seen(long ms) throws Exception { SoundWalkRig.until(ms, () -> first >= 0); if (from < 0) from = SystemClock.uptimeMillis(); }

        void done() throws Exception { over = true; join(10_000); }

        String told() {
            return first < 0 ? "not at all" : (first - from) + " ms after it was looked for, " + (early ? "the rest still being read" : "with the whole of it read");
        }
    }

    /** Whether a sound's file is still being read for its tape. */
    private static boolean reading(SoundWalkRig w, String label) throws Exception {
        String file = "song".equals(label) ? "TEST_hour_song" : "TEST_hour_hum";
        return SoundWalkRig.ui(() -> {
            Object cache = SoundWalkRig.get(w.strip(), "tapeWaveformCache");
            for (Object k : (java.util.Set<?>) SoundWalkRig.get(cache, "inFlight")) if (k.toString().contains(file)) return true;
            return false;
        });
    }

    /** Whether the bar shows a tape right of the playhead: bands that sound and stop on a dark ground, not one plain colour. */
    @SuppressWarnings("unchecked")
    private static boolean tape(SoundWalkRig w, String label) throws Exception {
        AudioClip c = w.sound(label);
        float d = w.app.getResources().getDisplayMetrics().density;
        Rect r = SoundWalkRig.ui(() -> {
            EditorTimelineView t = w.strip();
            RectF b = ((Function<String, RectF>) SoundWalkRig.get(t, "soundBody")).apply(c.getId());
            if (b == null) return null;
            b = new RectF(b);
            t.requestRectangleOnScreen(new Rect(0, Math.round(b.top), 1, Math.round(b.bottom)), true);
            b.offset(-(Float) SoundWalkRig.get(t, "scrollOffsetPx"), 0);
            float mid = t.getWidth() / 2f;
            int[] o = new int[2];
            t.getLocationOnScreen(o);
            float left = Math.max(b.left, mid + 12 * d), right = Math.min(b.right, mid + 112 * d);
            return right - left < 40 * d ? null : new Rect(Math.round(o[0] + left), Math.round(o[1] + b.top + 3 * d), Math.round(o[0] + right), Math.round(o[1] + b.bottom - 3 * d));
        });
        if (r == null) return false;
        Bitmap b = Emu.screen();
        if (b == null || r.left < 0 || r.top < 0 || r.right > b.getWidth() || r.bottom > b.getHeight() || r.height() < 12 * d) return false;
        int dark = 0, coloured = 0, all = 0;
        for (int y = r.top; y < r.bottom; y += 2) for (int x = r.left; x < r.right; x += 2) {
            int p = b.getPixel(x, y), hi = Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))), lo = Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p)));
            all++;
            if (hi < 50) dark++;
            if (hi - lo > 50 && hi > 80) coloured++;
        }
        return dark > all * 0.12 && coloured > all * 0.12;
    }

    /** The playhead at a minute, by the time display. */
    private static void goTo(SoundWalkRig w, int minute) throws Exception {
        w.tap(R.id.time_current);
        w.type(String.format(Locale.US, "%d:%02d:04.000", minute / 60, minute % 60));
        long at = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        w.check(Math.abs(at - (minute * 60_000L + 4000)) <= 100, "the playhead went to minute " + minute + ": " + at);
    }

    // ── the sounds ──────────────────────────────────────────────────────────────────────────────────────────────

    /** One minute of AAC, packet by packet, and what they are. */
    private static MediaFormat minute(List<byte[]> packets) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 64_000);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        MediaFormat made = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long n = 0, end = 60L * RATE;
        boolean told = false, out = false;
        while (!out) {
            int in = told ? -1 : enc.dequeueInputBuffer(5000);
            if (in >= 0) {
                ByteBuffer b = enc.getInputBuffer(in);
                b.clear();
                long at = n;
                while (n < end && b.remaining() >= 2 && n - at < 2048) {
                    double s = n / (double) RATE;
                    b.putShort((short) (n % RATE < RATE / 2 ? 9000 * Math.sin(2 * Math.PI * 440 * s) + 6000 * Math.sin(2 * Math.PI * 3000 * s) + 4000 * Math.sin(2 * Math.PI * 80 * s) : 0));
                    n++;
                }
                told = n >= end;
                enc.queueInputBuffer(in, 0, (int) (n - at) * 2, at * 1_000_000L / RATE, told ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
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
            out = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            enc.releaseOutputBuffer(o, false);
        }
        enc.stop();
        enc.release();
        return made;
    }

    /** That minute laid down again and again. */
    private static File longSound(SoundWalkRig w, String name, int minutes, MediaFormat made, List<byte[]> packets) throws Exception {
        long t0 = SystemClock.uptimeMillis();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        File to = new File(w.app.getFilesDir(), "TEST_hour_" + name + ".m4a");
        MediaMuxer m = new MediaMuxer(to.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = m.addTrack(made);
        m.start();
        long k = 0, all = minutes * 60L * RATE / 1024;
        for (; k < all; k++) {
            byte[] a = packets.get((int) (k % packets.size()));
            info.set(0, a.length, k * 1024 * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            m.writeSampleData(track, ByteBuffer.wrap(a), info);
        }
        m.stop();
        m.release();
        w.say("INFO  " + minutes + " minutes of sound, " + to.length() / 1024 + " KB, made in " + (SystemClock.uptimeMillis() - t0) + " ms");
        return to;
    }
}
