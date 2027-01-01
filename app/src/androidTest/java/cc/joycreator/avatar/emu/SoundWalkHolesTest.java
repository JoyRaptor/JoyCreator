package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.looks.StateWalkFilmMaker;
import com.fadcam.ui.faditor.compositor.MasterPlaybackEngine;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE: a film whose recorder lost blocks of its sound (STU-exportholes), put in Studio as it is. Every second has a click of its
 * own pitch, and the picture's block jumps to the right with it for 0.2 s. Where is each click in the exported film, and where is
 * the playhead when the preview plays it? Real files: AAC made on the phone, written by Android's own muxer with pieces left out and
 * the times of the others as they were.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesTest {
    private static final int RATE = 48000, PIECE = 1024, SECONDS = 20, FPS = 20;
    /** A click may be off by this: about a piece and a half, or one picture where pictures are asked. */
    private static final double MAY = 30;

    /** A film and what is in it: for each piece it has, its number in the whole sound and its time. */
    private static final class Made {
        final String name;
        File file;
        final List<Integer> piece = new ArrayList<>();
        final List<Long> us = new ArrayList<>();
        double missing;
        Made(String name) { this.name = name; }
    }

    private interface Lost { boolean at(double second); }

    private static double pitch(int second) { return 1000 + 150 * second; }

    /** The whole sound, piece by piece: a quiet hum, and 30 ms of its own pitch at each second. */
    private static MediaFormat sound(List<byte[]> pieces) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        MediaFormat made = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long n = 0, end = (long) SECONDS * RATE;
        boolean told = false, out = false;
        while (!out) {
            int in = told ? -1 : enc.dequeueInputBuffer(5000);
            if (in >= 0) {
                ByteBuffer b = enc.getInputBuffer(in);
                b.clear();
                long at = n;
                while (n < end && b.remaining() >= 2 && n - at < 2048) {
                    double s = n / (double) RATE, into = s - Math.floor(s);
                    b.putShort((short) (32767 * (0.02 * Math.sin(2 * Math.PI * 200 * s)
                            + (s >= 1 && into < 0.03 ? 0.5 * Math.sin(2 * Math.PI * pitch((int) s) * into) : 0))));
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
                pieces.add(a);
            }
            out = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            enc.releaseOutputBuffer(o, false);
        }
        enc.stop();
        enc.release();
        return made;
    }

    /** The silent film's pictures, and this of the sound: pieces go eight at a time, as one of the encoder's buffers held. */
    private static Made film(SoundWalkRig w, String name, File silent, MediaFormat f, List<byte[]> pieces, boolean eights, Lost lost) throws Exception {
        Made m = new Made(name);
        m.file = new File(w.app.getFilesDir(), "TEST_holes_" + name.replace(' ', '_') + ".mp4");
        MediaMuxer mux = new MediaMuxer(m.file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(silent.getPath());
        x.selectTrack(0);
        int pictures = mux.addTrack(x.getTrackFormat(0)), sound = mux.addTrack(f);
        mux.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        ByteBuffer b = ByteBuffer.allocate(1 << 20);
        for (int n; (n = x.readSampleData(b, 0)) >= 0; x.advance()) {
            info.set(0, n, x.getSampleTime(), (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            mux.writeSampleData(pictures, b, info);
        }
        x.release();
        for (int k = 0; k < pieces.size(); k++) {
            int first = k - k % 8;
            if (lost.at(first * (double) PIECE / RATE)) { m.missing += PIECE / (double) RATE; continue; }
            long us = eights ? first * (long) PIECE * 1_000_000L / RATE + k % 8 * 3000L : k * (long) PIECE * 1_000_000L / RATE;
            m.piece.add(k);
            m.us.add(us);
            info.set(0, pieces.get(k).length, us, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            mux.writeSampleData(sound, ByteBuffer.wrap(pieces.get(k)), info);
        }
        mux.stop();
        mux.release();
        // what the file says of itself, by Android's own reader
        x = new MediaExtractor();
        x.setDataSource(m.file.getPath());
        x.selectTrack(1);
        int n = 0;
        long off = 0, most = 0, before = -1;
        for (long t; (t = x.getSampleTime()) >= 0; x.advance()) {
            if (n < m.us.size()) off = Math.max(off, Math.abs(t - m.us.get(n)));
            if (before >= 0) most = Math.max(most, t - before);
            before = t;
            n++;
        }
        x.release();
        w.check(n == m.us.size() && off < 1000, String.format(Locale.US, "%s: the file holds %d pieces, %.1f s missing, the longest step from one to the next %d ms; times as given to %d us",
                name, n, m.missing, most / 1000, off));
        return m;
    }

    private static List<Made> films(SoundWalkRig w) throws Exception {
        File silent = new File(w.app.getFilesDir(), "TEST_holes_silent.mp4");
        // the block stands left, and right for the first 0.2 s of each second
        StateWalkFilmMaker.make(silent, FPS, SECONDS * FPS, false, i -> i >= FPS && i % FPS < FPS / 5 ? 220 : 0);
        List<byte[]> pieces = new ArrayList<>();
        MediaFormat f = sound(pieces);
        List<Made> l = new ArrayList<>();
        l.add(film(w, "no holes", silent, f, pieces, false, t -> false));
        l.add(film(w, "many small holes", silent, f, pieces, false, t -> t % 2 >= 0.3 && t % 2 < 0.47));
        l.add(film(w, "one large hole", silent, f, pieces, false, t -> t >= 7.2 && t < 7.65));
        l.add(film(w, "stamped in eights", silent, f, pieces, true, t -> t % 2 >= 0.3 && t % 2 < 0.47));
        return l;
    }

    /** Each click by its pitch: second -> sample it begins at. */
    private static TreeMap<Integer, Integer> clicks(double[] x, int rate) {
        TreeMap<Integer, Integer> at = new TreeMap<>();
        int last = -rate;
        for (int i = 0; i < x.length; i++) {
            if (Math.abs(x[i]) < 0.12) continue;
            if (i - last > rate / 5) {
                int n = rate / 50, best = -1;
                double most = 0;
                for (int s = 1; s < SECONDS && i + n <= x.length; s++) {
                    double re = 0, im = 0;
                    for (int k = 0; k < n; k++) {
                        double p = 2 * Math.PI * pitch(s) * k / rate;
                        re += x[i + k] * Math.cos(p);
                        im += x[i + k] * Math.sin(p);
                    }
                    if (Math.hypot(re, im) > most) { most = Math.hypot(re, im); best = s; }
                }
                if (best > 0 && !at.containsKey(best)) at.put(best, i);
            }
            last = i;
        }
        return at;
    }

    private interface Way { void go(ExportManager m, ExportManager.ExportListener l); }

    private static File made(SoundWalkRig w, String name, Way way) throws Exception {
        HandlerThread thread = new HandlerThread("holes-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<Exception> bad = new AtomicReference<>();
        ExportManager.ExportListener l = new ExportManager.ExportListener() {
            @Override public void onExportStarted(@NonNull String outputPath) { }
            @Override public void onExportProgress(float progress) { }
            @Override public void onExportProgressDetailed(float pr, int ii, int ic, long b, long e) { }
            @Override public void onExportFinalizing() { }
            @Override public void onChunkPhase(@NonNull String phase) { }
            @Override public void onExportCompleted(@NonNull String outputPath, @NonNull ExportResult result) { path.set(outputPath); done.countDown(); }
            @Override public void onExportError(@NonNull Exception e) { bad.set(e); done.countDown(); }
        };
        try {
            new Handler(thread.getLooper()).post(() -> {
                ExportManager m = new ExportManager(w.app, SharedPreferencesManager.getInstance(w.app));
                m.setExportListener(l);
                way.go(m, l);
            });
            if (!done.await(400, TimeUnit.SECONDS)) throw new AssertionError(name + ": the export did not finish in time");
        } finally {
            thread.quitSafely();
        }
        if (bad.get() != null) throw bad.get();
        return Emu.exportedFile(w.app, path.get(), "holes-" + name);
    }

    /** The film alone, {@code speed} times as fast, whole or with 9.5 to 12.5 s cut out. */
    private static FaditorProject project(SoundWalkRig w, Made m, float speed, boolean cut) {
        return cut ? project(w, m, speed, new long[][]{{0, 9500}, {12_500, SECONDS * 1000}}) : project(w, m, speed, new long[][]{{0, SECONDS * 1000}});
    }

    private static FaditorProject project(SoundWalkRig w, Made m, float speed, long[][] parts) {
        FaditorProject p = new FaditorProject("TEST sound walk " + w.walk);
        for (long[] q : parts) {
            Clip c = new Clip(Uri.fromFile(m.file), SECONDS * 1000);
            c.setOutPointMs(q[1]);
            c.setInPointMs(q[0]);
            c.setSpeedMultiplier(speed);
            p.getTimeline().addClip(c);
        }
        return p;
    }

    private static String three(TreeMap<Integer, Double> off) {
        if (off.isEmpty()) return "no click";
        List<Integer> k = new ArrayList<>(off.keySet());
        int a = k.get(0), b = k.get(k.size() / 2), c = k.get(k.size() - 1);
        return String.format(Locale.US, "%+.0f ms at %d s, %+.0f at %d s, %+.0f at %d s", off.get(a), a, off.get(b), b, off.get(c), c);
    }

    private static void told(SoundWalkRig w, String who, TreeMap<Integer, Double> off, int wanted) { told(w, who, off, wanted, MAY); }

    private static void told(SoundWalkRig w, String who, TreeMap<Integer, Double> off, int wanted, double may) {
        double worst = 0;
        for (double d : off.values()) worst = Math.max(worst, Math.abs(d));
        w.check(off.size() == wanted && worst <= may, who + ": " + off.size() + " of " + wanted + " clicks; off by " + three(off));
    }

    /** STU-exportholes: the exported film, and the sound alone, against the same of the film without holes. */
    @Test public void films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-films");
        w.step("the sound alone, every film", () -> {
            List<Made> all = films(w);
            for (float speed : new float[]{1f, 1.5f, 0.5f}) for (boolean cut : new boolean[]{false, true}) {
                TreeMap<Integer, Integer> right = null;
                for (Made m : all) {
                    String who = String.format(Locale.US, "sound alone, %s, speed %.1f%s", m.name, speed, cut ? ", cut 9.5 to 12.5 s" : "");
                    File to = new File(w.app.getCacheDir(), "TEST_holes.m4a");
                    SoundWalkRig.Film f = new SoundWalkRig.Film(made(w, "sound.m4a", (x, l) -> x.exportAudioOnly(project(w, m, speed, cut), to.getPath(), l)), false);
                    TreeMap<Integer, Integer> at = clicks(f.left, f.rate);
                    if (right == null) {
                        right = at;
                        // the encoder's own run-up is in every film alike; told here, taken out below
                        TreeMap<Integer, Double> own = new TreeMap<>();
                        for (int s : at.keySet()) own.put(s, at.get(s) * 1000.0 / f.rate - (cut && s > 9 ? s - 3 : s) * 1000.0 / speed);
                        w.say("INFO  " + who + ": " + at.size() + " clicks, against the clock " + three(own));
                        w.check(at.size() == (cut ? 16 : 19), who + ": every click is there");
                        continue;
                    }
                    TreeMap<Integer, Double> off = new TreeMap<>();
                    for (int s : at.keySet()) if (right.containsKey(s)) off.put(s, (at.get(s) - right.get(s)) * 1000.0 / f.rate);
                    // stamped in bunches, a cut is up to a bunch off, holes or none (ExportHolesTest measures it): not asked here
                    told(w, who, off, right.size(), cut && m.name.contains("eights") ? MAY + 171 / speed : MAY);
                    w.say("INFO  " + who + ": " + f.lengthMs + " ms long");
                }
            }
            // the whole film: the click against the picture that jumps with it
            for (Made m : all.subList(0, 3)) {
                File f = made(w, "film.mp4", (x, l) -> x.export(project(w, m, 1f, false)));
                SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
                TreeMap<Integer, Integer> at = clicks(heard.left, heard.rate);
                TreeMap<Integer, Double> off = new TreeMap<>();
                for (int s : new int[]{1, 9, 19}) {
                    double seen = jumps(f, s);
                    if (at.containsKey(s) && !Double.isNaN(seen)) off.put(s, at.get(s) * 1000.0 / heard.rate - seen);
                }
                double worst = 0;
                for (double d : off.values()) worst = Math.max(worst, Math.abs(d));
                w.check(off.size() == 3 && worst <= MAY + 1000.0 / FPS, "film, " + m.name + ": the click against its picture " + three(off) + " (" + heard + ")");
            }
        });
        w.end();
    }

    /** When the block jumps to the right near this second of a film, ms; NaN when it is not seen. */
    private static double jumps(File f, int second) throws Exception {
        List<Long> times = new ArrayList<>();
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) x.selectTrack(i);
        for (long t; (t = x.getSampleTime()) >= 0; x.advance()) if (Math.abs(t - second * 1_000_000L) < 260_000) times.add(t);
        x.release();
        java.util.Collections.sort(times);
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        m.setDataSource(f.getPath());
        try {
            for (long t : times) {
                Bitmap b = m.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) continue;
                // left the block covers 20 to 140 of 640, right 460 to 580; it is orange, the bars are grey
                int p = b.getPixel(b.getWidth() * 520 / 640, b.getHeight() / 2);
                if (Color.red(p) - Color.blue(p) > 50) return t / 1000.0;
            }
        } finally {
            m.release();
        }
        return Double.NaN;
    }

    /** What the film's own player gives to the phone; a part begins wherever the player sets its clock anew. */
    private static final class Tail extends BaseAudioProcessor {
        final List<ByteArrayOutputStream> parts = new ArrayList<>();
        int rate = RATE, sides = 1;

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            rate = in.sampleRate;
            sides = in.channelCount;
            return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            byte[] x = new byte[in.remaining()];
            if (x.length == 0) return;
            in.get(x);
            replaceOutputBuffer(x.length).put(x).flip();
            synchronized (this) {
                if (parts.isEmpty()) parts.add(new ByteArrayOutputStream());
                parts.get(parts.size() - 1).write(x, 0, x.length);
            }
        }

        @Override protected void onFlush() { synchronized (this) { parts.add(new ByteArrayOutputStream()); } }

        synchronized List<double[]> heard() {
            List<double[]> l = new ArrayList<>();
            for (ByteArrayOutputStream p : parts) {
                java.nio.ShortBuffer b = ByteBuffer.wrap(p.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer();
                double[] x = new double[b.remaining() / sides];
                for (int i = 0; i < x.length; i++) x[i] = b.get(i * sides) / 32768.0;
                l.add(x);
            }
            return l;
        }
    }

    /**
     * STU-exportholes, the preview beside it: where the playhead stands when a click comes out. The player's clock counts the sound
     * it gave, from the time of the piece a part began with; it begins a new part when the pieces' own times are more than 0.2 s away.
     * So: the click's place in its part, and the time of the part's first piece, both from what was really played.
     */
    @Test public void preview() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-preview");
        w.step("played from the start", () -> {
            List<Made> all = films(w);
            double[] whole = new SoundWalkRig.Film(all.get(0).file, false).left;
            TreeMap<Integer, Integer> inFile = clicks(whole, RATE);
            w.check(inFile.size() == SECONDS - 1, "the whole sound has every click: " + inFile.size());
            for (Made m : all) {
                List<Tail> tails = new CopyOnWriteArrayList<>();
                MasterPlaybackEngine.debugTail = () -> {
                    Tail t = new Tail();
                    tails.add(t);
                    return t;
                };
                try {
                    // split at 10 s, nothing taken out: a film of one clip plays in another player, which has no place to listen at
                    w.open(project(w, m, 1f, new long[][]{{0, 10_000}, {10_000, SECONDS * 1000}}));
                    SoundWalkRig.ui(() -> w.a.findViewById(R.id.btn_play_pause).performClick());
                    long end = SystemClock.uptimeMillis() + 90_000;
                    while (SystemClock.uptimeMillis() < end && SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) < SECONDS * 1000 - 400) SystemClock.sleep(200);
                    long got = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
                    w.check(got >= SECONDS * 1000 - 400, "preview, " + m.name + ": played to " + got + " ms");
                } finally {
                    MasterPlaybackEngine.debugTail = null;
                }
                TreeMap<Integer, Double> off = new TreeMap<>();
                int began = 0;
                for (Tail t : tails) for (double[] x : t.heard()) {
                    TreeMap<Integer, Integer> at = clicks(x, t.rate);
                    if (!at.isEmpty()) began++;
                    for (int s : at.keySet()) {
                        if (!inFile.containsKey(s)) continue;
                        int piece = inFile.get(s) / PIECE, here = m.piece.indexOf(piece);
                        int first = here - (int) Math.round((at.get(s) - inFile.get(s) % PIECE) / (double) PIECE);
                        if (here < 0 || first < 0) { w.say("INFO  " + m.name + ": the click of " + s + " s cannot be placed"); continue; }
                        double playhead = m.us.get(first) / 1000.0 + at.get(s) * 1000.0 / t.rate, right = piece * 1000.0 * PIECE / RATE + inFile.get(s) % PIECE * 1000.0 / RATE;
                        off.put(s, playhead - right);
                    }
                }
                // The player lets its clock run up to 0.2 s off before it sets it anew.
                told(w, "preview, " + m.name + " (the player set its clock " + began + " times)", off, SECONDS - 1, 200 + MAY);
                StringBuilder each = new StringBuilder();
                for (int s : off.keySet()) each.append(String.format(Locale.US, " %d:%+.0f", s, off.get(s)));
                w.say("INFO  preview, " + m.name + ", each click, s:ms" + each);
                SoundWalkRig.ui(() -> { w.a.finish(); return null; });
                Emu.sleep(1500);
            }
        });
        w.end();
    }

    private interface Put { FaditorProject in(Made m) throws Exception; }

    /** A sound made of one of the films, against the same made of the film without holes. */
    private static void beside(SoundWalkRig w, String who, List<Made> all, int wanted, boolean gaps, Put put) throws Exception {
        TreeMap<Integer, Integer> right = null;
        for (Made m : all) {
            File to = new File(w.app.getCacheDir(), "TEST_holes.m4a");
            FaditorProject p = put.in(m);
            SoundWalkRig.Film f = new SoundWalkRig.Film(made(w, "sound.m4a", (x, l) -> {
                try {
                    java.lang.reflect.Field g = ExportManager.class.getDeclaredField("silenceAsGaps");
                    g.setAccessible(true);
                    if (gaps) g.setBoolean(x, true);
                } catch (ReflectiveOperationException e) {
                    l.onExportError(e);
                    return;
                }
                x.exportAudioOnly(p, to.getPath(), l);
            }), false);
            TreeMap<Integer, Integer> at = clicks(f.left, f.rate);
            if (right == null) {
                right = at;
                w.check(at.size() == wanted, who + ", no holes: " + at.size() + " of " + wanted + " clicks, " + f.lengthMs + " ms; what is heard: " + digest(f));
                continue;
            }
            TreeMap<Integer, Double> off = new TreeMap<>();
            for (int s : at.keySet()) if (right.containsKey(s)) off.put(s, (at.get(s) - right.get(s)) * 1000.0 / f.rate);
            told(w, who + ", " + m.name, off, right.size());
        }
    }

    /** Every sample of both sides, to hold beside another build's. */
    private static String digest(SoundWalkRig.Film f) throws Exception {
        java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
        ByteBuffer b = ByteBuffer.allocate(8);
        for (double[] side : new double[][]{f.left, f.right}) for (double v : side) {
            b.clear();
            b.putDouble(v);
            d.update(b.array());
        }
        byte[] x = d.digest();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) s.append(String.format("%02x", x[i]));
        return s.toString();
    }

    private static com.fadcam.ui.faditor.model.AudioClip lane(Made m, long at, long in, long out) {
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(Uri.fromFile(m.file), SECONDS * 1000);
        a.setOutPointMs(out);
        a.setInPointMs(in);
        a.setLabel("taken out");
        a.setLayerId("voice");
        a.setOffsetMs(at);
        return a;
    }

    /** STU-exportholes: the other ways such a film's sound comes into an export. */
    @Test public void others() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-others");
        w.step("every other way", () -> {
            List<Made> all = films(w).subList(0, 3);
            long end = SECONDS * 1000;
            long[][] whole = {{0, end}};
            beside(w, "sound taken out, its film muted", all, 19, false, m -> {
                FaditorProject p = project(w, m, 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                p.getTimeline().addAudioClip(lane(m, 0, 0, end), false);
                return p;
            });
            beside(w, "sound taken out, over its film, both heard", all, 19, false, m -> {
                FaditorProject p = project(w, m, 1f, whole);
                p.getTimeline().addAudioClip(lane(m, 0, 0, end), false);
                return p;
            });
            beside(w, "sound taken out, laid at 3 s, a long film's pass", all, 16, true, m -> {
                FaditorProject p = project(w, m, 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                p.getTimeline().addAudioClip(lane(m, 3000, 0, 17_000), false);
                return p;
            });
            beside(w, "a small film over a still one", all, 19, false, m -> {
                FaditorProject p = project(w, all.get(0), 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                Clip o = new Clip(Uri.fromFile(m.file), end);
                o.setOutPointMs(end);
                o.setLayerId("video");
                o.setOverlayStartMs(0);
                o.setOverlayAudioEnabled(true);
                o.setAudioMuted(false);
                p.getTimeline().addOverlayClip(o);
                return p;
            });
            beside(w, "four clips of one film", all, 17, false, m -> project(w, m, 1f, new long[][]{{10_500, 15_500}, {0, 4300}, {4300, 9500}, {16_500, end}}));
            // the large hole is 7.17 to 7.68 s: the first clip begins in it, and the second in the last small one
            beside(w, "clips that begin in a hole", all, 12, false, m -> project(w, m, 1f, new long[][]{{7400, 14_350}, {14_400, end}}));
            beside(w, "a blend of two clips", all, 18, false, m -> {
                FaditorProject p = project(w, m, 1f, new long[][]{{0, 9500}, {10_500, end}});
                p.getTimeline().addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 400, 0));
                return p;
            });
            beside(w, "an effect on it", all, 19, false, m -> {
                FaditorProject p = project(w, m, 1f, whole);
                p.getTimeline().getClip(0).getOrCreateAudioFx().add("echo");
                return p;
            });
        });
        w.step("reading the index of a film of 54 minutes", () -> {
            List<byte[]> pieces = new ArrayList<>();
            MediaFormat f = sound(pieces);
            File file = new File(w.app.getFilesDir(), "TEST_holes_long.mp4");
            MediaMuxer mux = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int track = mux.addTrack(f);
            mux.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int n = 0, lost = 0;
            for (int k = 0; k < 54 * 60 * RATE / PIECE; k++) {
                if ((k - k % 8) * (double) PIECE / RATE % 29 >= 7.3 && (k - k % 8) * (double) PIECE / RATE % 29 < 7.47) { lost++; continue; }
                byte[] a = pieces.get(k % pieces.size());
                info.set(0, a.length, k * (long) PIECE * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                mux.writeSampleData(track, ByteBuffer.wrap(a), info);
                n++;
            }
            mux.stop();
            mux.release();
            Class<?> index = Class.forName("com.fadcam.ui.faditor.export.AacIndex");
            long t0 = System.nanoTime();
            index.getMethod("fit", android.content.Context.class, Uri.class, long.class, long.class).invoke(null, w.app, Uri.fromFile(file), 0L, 54 * 60_000L);
            long t1 = System.nanoTime();
            java.lang.reflect.Field read = index.getDeclaredField("READ");
            read.setAccessible(true);
            Object ix = ((java.util.Map<?, ?>) read.get(null)).get(Uri.fromFile(file).toString());
            java.lang.reflect.Method holes = index.getDeclaredMethod("holes");
            holes.setAccessible(true);
            Object found = holes.invoke(ix);
            long t2 = System.nanoTime();
            java.lang.reflect.Method count = found.getClass().getMethod("count"), us = found.getClass().getMethod("missingUs");
            long said = (Long) us.invoke(found) / 1000, real = Math.round(lost * 1000.0 * PIECE / RATE);
            w.check(Math.abs(said - real) < 20, String.format(Locale.US, "54 minutes, %d pieces, %d MB: the index read in %d ms, its holes found in %d ms: %d holes, %d ms of %d",
                    n, file.length() >> 20, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, (Integer) count.invoke(found), said, real));
            file.delete();
        });
        w.end();
    }
}