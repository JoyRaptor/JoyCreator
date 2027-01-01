package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;

/**
 * A film made in parts is finished, and whole: every picture there once and in its order, every second's click in its place, also over
 * the place where the parts are joined. An emulator cannot join parts (our FFmpeg is an ARM library), so this is for a phone.
 *
 * <p>For a phone that is in use. The project is only in memory: saved, it would be copied into the person's Joy Creator folder. The
 * film is made up in the cache and the export is told to write there. The export keeps its parts in the app's own store and throws out
 * those of the person's films when room is short: with too little room nothing is made at all, and at the end theirs are compared.</p>
 *
 * <p>What it takes away is its own: its folder in the cache has a name of its own, and in it a folder named as each project it made.
 * So a run that was broken off is cleared by the next one.</p>
 */
@RunWith(AndroidJUnit4.class)
public class FilmInPartsPhoneTest {
    private static final int W = 640, H = 360, FPS = 30, BITS = 14, CELL = 40, RATE = 44100;
    /** Six clips of 65 s: the first five are a part (from 300 s on), the last is one (60 s and more). */
    private static final int CLIPS = 6, CLIP_S = 65;
    private static final long GB = 1024L * 1024 * 1024, SPARE = GB / 2;
    /** The export's own limits (ExportManager.RENDER_CACHE_*): past them it throws out the parts of other films. */
    private static final long KEPT_MOST = 6 * GB, FREE_LEAST = 4 * GB;
    /** Two encodings put a fixed delay before the sound, ms; beside it a click may be off by MAY from where the made-up film has it. */
    private static final double DELAY = 100, MAY = 30;

    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext();
    private final File mine = new File(app.getCacheDir(), "TEST_film_in_parts"), parts = new File(app.getFilesDir(), "faditor/chunks");

    @Test public void finishedAndWhole() throws Exception {
        assumeTrue("SKIPPED: the parts are joined by our FFmpeg, an ARM library", Build.SUPPORTED_ABIS[0].startsWith("arm"));
        clear();
        long free = Math.min(app.getFilesDir().getUsableSpace(), app.getExternalFilesDir(null).getUsableSpace()), kept = size(parts);
        say(String.format(Locale.US, "room: %.1f GB free, %.1f GB of parts kept", free / (double) GB, kept / (double) GB));
        assumeTrue("SKIPPED: too little room, the export would throw out parts of the person's own films", free >= FREE_LEAST + SPARE && kept <= KEPT_MOST - SPARE);
        TreeMap<String, Long> theirs = files(parts);
        File notes = new File(app.getExternalFilesDir(null), "faditor_export_errors");
        TreeMap<String, Long> theirNotes = files(notes);

        FaditorProject p = new FaditorProject("TEST film in parts");
        File own = new File(mine, p.getId()), ownParts = new File(parts, p.getId());
        assertTrue("no such parts yet", !ownParts.exists());
        assertTrue("a folder of its own", own.mkdirs());
        try {
            int frames = CLIPS * CLIP_S * FPS;
            File film = new File(own, "film.mp4"), made = new File(own, "made.mp4");
            long t0 = SystemClock.elapsedRealtime();
            make(film, frames, i -> true);
            say("the film is made in " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s");
            Found right = look(film);
            assertNull("the made-up film itself is whole", right.wrong(frames, null));
            for (int i = 0; i < CLIPS; i++) {
                Clip c = new Clip(Uri.fromFile(film), CLIPS * CLIP_S * 1000L);
                c.setOutPointMs((i + 1) * CLIP_S * 1000L);
                c.setInPointMs(i * CLIP_S * 1000L);
                p.getTimeline().addClip(c);
            }
            t0 = SystemClock.elapsedRealtime();
            String at = export(p, made);
            assertEquals("written where it was told", made.getPath(), at);
            long took = (SystemClock.elapsedRealtime() - t0) / 1000;
            SystemClock.sleep(8000);    // after "done" the export tidies its parts
            int made2 = 0;
            for (String n : files(ownParts).keySet()) if (n.matches(".*part_.*\\.mp4")) made2++;
            say("the export took " + took + " s, in " + made2 + " parts, " + made.length() / 1024 + " KB");
            assertEquals("made in parts", 2, made2);
            Found is = look(made);
            say("film: " + right);
            say("export: " + is);
            String wrong = is.wrong(frames, right);
            say(wrong == null ? "whole" : "NOT WHOLE: " + wrong);
            assertNull(wrong);
        } finally {
            clear();
            SystemClock.sleep(1000);
            clear();
            for (String n : files(notes).keySet()) {
                if (!theirNotes.containsKey(n) && new File(n).getName().startsWith("export_trace_")) new File(n).delete();
            }
            TreeMap<String, Long> now = files(parts);
            say(now.equals(theirs) ? "the person's own parts are as before, " + theirs.size() + " files" : "THE KEPT PARTS CHANGED: " + theirs.size() + " files before, " + now.size() + " now");
            assertEquals("the person's own parts are untouched", theirs, now);
            assertTrue("nothing of this test is left", !mine.exists());
        }
    }

    /** The eye and the ear of this test: a film that lacks three pictures and a click is not called whole. */
    @Test public void aFaultIsSeen() throws Exception {
        clear();
        File own = new File(mine, UUID.randomUUID().toString());
        assertTrue(own.mkdirs());
        try {
            File film = new File(own, "film.mp4"), bad = new File(own, "bad.mp4");
            make(film, 8 * FPS, i -> true);
            Found right = look(film);
            assertNull(right.wrong(8 * FPS, null));
            make(bad, 8 * FPS, i -> i < 100 || i > 102);
            String said = look(bad).wrong(8 * FPS, right);
            say("a film with a fault: " + said);
            assertTrue("seen: " + said, said != null && said.contains("3 pictures are missing: 100") && said.contains("no click at 3 s"));
        } finally {
            clear();
        }
    }

    private String export(FaditorProject p, File to) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] at = new String[1];
        Exception[] bad = new Exception[1];
        ExportManager[] m = new ExportManager[1];
        ins.runOnMainSync(() -> {
            m[0] = new ExportManager(app, SharedPreferencesManager.getInstance(app));
            m[0].setExportListener(new ExportManager.ExportListener() {
                @Override public void onExportStarted(@NonNull String path) { }
                @Override public void onExportProgress(float progress) { }
                @Override public void onExportProgressDetailed(float progress, int item, int items, long bytes, long etaMs) { }
                @Override public void onExportFinalizing() { }
                @Override public void onChunkPhase(@NonNull String phase) { say("phase: " + phase); }
                @Override public void onExportCompleted(@NonNull String path, @NonNull ExportResult r) { at[0] = path; done.countDown(); }
                @Override public void onExportError(@NonNull Exception e) { bad[0] = e; done.countDown(); }
            });
            m[0].exportChunked(p, to.getPath());
        });
        if (!done.await(20, TimeUnit.MINUTES)) {
            ins.runOnMainSync(() -> m[0].cancel());
            SystemClock.sleep(3000);
            throw new AssertionError("the export was not done in 20 minutes");
        }
        if (bad[0] != null) throw bad[0];
        return at[0];
    }

    // ── what is its own ──

    /** Away with every project this test made, here and in the export's store. Each is known by its folder in {@link #mine}. */
    private void clear() {
        File[] made = mine.listFiles();
        if (made != null) {
            for (File d : made) {
                if (!d.getName().matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) continue;
                flatAway(new File(parts, d.getName()));
                flatAway(d);
            }
        }
        mine.delete();
    }

    /** A folder with only files in it. */
    private static void flatAway(File d) {
        File[] in = d.listFiles();
        if (in != null) for (File f : in) if (f.isFile()) f.delete();
        d.delete();
    }

    private static TreeMap<String, Long> files(File d) {
        TreeMap<String, Long> all = new TreeMap<>();
        File[] in = d.listFiles();
        if (in != null) for (File f : in) if (f.isDirectory()) all.putAll(files(f)); else all.put(f.getPath(), f.length());
        return all;
    }

    private static long size(File d) {
        long sum = 0;
        for (long n : files(d).values()) sum += n;
        return sum;
    }

    private static void say(String line) { Log.i("FilmInParts", "film-in-parts " + line); }

    // ── the made-up film: each picture carries its number in light and dark fields, each second begins with a click ──

    private static void make(File out, int frames, IntPredicate has) throws Exception {
        List<byte[]> sound = new ArrayList<>();
        List<Long> soundAt = new ArrayList<>();
        MediaFormat heard = sound(frames / FPS, s -> has.test(s * FPS + 10), sound, soundAt);
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 1_500_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1, ears = -1, next = 0;
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long until = SystemClock.uptimeMillis() + 600_000;
            for (int sent = 0; ; ) {
                if (SystemClock.uptimeMillis() > until) throw new AssertionError("the test's film was not made in ten minutes");
                while (sent < frames && !has.test(sent)) sent++;
                int in = sent <= frames ? encoder.dequeueInputBuffer(5000) : -1;
                if (in >= 0) {
                    long at = sent * 1_000_000L / FPS;
                    if (sent < frames) {
                        paint(encoder.getInputImage(in), sent);
                        encoder.queueInputBuffer(in, 0, W * H * 3 / 2, at, 0);
                    } else {
                        encoder.queueInputBuffer(in, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    }
                    sent++;
                }
                int o = encoder.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.getOutputFormat());
                    ears = muxer.addTrack(heard);
                    muxer.start();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        for (; next < sound.size() && soundAt.get(next) <= info.presentationTimeUs; next++) hear(muxer, ears, sound.get(next), soundAt.get(next));
                        muxer.writeSampleData(track, encoder.getOutputBuffer(o), info);
                    }
                    encoder.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            for (; next < sound.size(); next++) hear(muxer, ears, sound.get(next), soundAt.get(next));
        } finally {
            encoder.release();
            if (track >= 0) muxer.stop();
            muxer.release();
        }
    }

    private static void hear(MediaMuxer m, int track, byte[] piece, long at) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        i.set(0, piece.length, at, MediaCodec.BUFFER_FLAG_KEY_FRAME);
        m.writeSampleData(track, ByteBuffer.wrap(piece), i);
    }

    /** Fields in two rows of eight: 0 is always light, 1 always dark, then the number's bits. */
    private static boolean light(int field, int number) { return field == 0 || field > 1 && (number >> (field - 2) & 1) == 1; }

    private static int left(int field) { return 20 + field % 8 * 76; }

    private static int top(int field) { return 100 + field / 8 * 100; }

    private static void paint(Image im, int number) {
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = im.getPlanes()[p];
            ByteBuffer b = plane.getBuffer();
            int step = p == 0 ? 1 : 2, gap = plane.getPixelStride();
            byte[] row = new byte[(W / step - 1) * gap + 1];
            for (int y = 0; y < H / step; y++) {
                b.position(y * plane.getRowStride());
                if (gap > 1) b.duplicate().get(row);    // the other colour may lie between
                for (int x = 0; x < W / step; x++) row[x * gap] = (byte) (p == 0 ? 90 : 128);
                if (p == 0) {
                    for (int i = 0; i < BITS + 2; i++) {
                        if (y < top(i) || y >= top(i) + CELL) continue;
                        for (int x = left(i); x < left(i) + CELL; x++) row[x * gap] = (byte) (light(i, number) ? 210 : 30);
                    }
                }
                b.position(y * plane.getRowStride());
                b.put(row);
            }
        }
    }

    /** 20 ms of a tone at the start of each second from 1 on, as AAC. */
    private static MediaFormat sound(int seconds, IntPredicate has, List<byte[]> pieces, List<Long> at) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 96_000);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaFormat told = null;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long n = 0, all = (long) seconds * RATE;
            for (boolean fed = false; ; ) {
                int in = fed ? -1 : encoder.dequeueInputBuffer(5000);
                if (in >= 0) {
                    ByteBuffer b = encoder.getInputBuffer(in).order(ByteOrder.LITTLE_ENDIAN);
                    long from = n;
                    for (; n < all && b.remaining() >= 2; n++) {
                        int second = (int) (n / RATE), within = (int) (n % RATE);
                        boolean on = second > 0 && within < RATE / 50 && has.test(second);
                        b.putShort((short) (on ? 16000 * Math.sin(2 * Math.PI * 1000 * within / RATE) : 0));
                    }
                    fed = n >= all;
                    encoder.queueInputBuffer(in, 0, b.position(), from * 1_000_000L / RATE, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int o = encoder.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    told = encoder.getOutputFormat();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        byte[] piece = new byte[info.size];
                        ByteBuffer b = encoder.getOutputBuffer(o);
                        b.position(info.offset);
                        b.get(piece);
                        pieces.add(piece);
                        at.add(info.presentationTimeUs);
                    }
                    encoder.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return told;
                }
            }
        } finally {
            encoder.release();
        }
    }

    // ── what is in a film ──

    private static final class Found {
        final List<Integer> numbers = new ArrayList<>();
        final List<Long> shownUs = new ArrayList<>();
        /** Second -> ms at which its click begins. */
        final TreeMap<Integer, Double> clicks = new TreeMap<>();

        /** null = whole. Clicks are held beside {@code right}, or beside the full seconds without it. */
        String wrong(int frames, Found right) {
            StringBuilder s = new StringBuilder();
            boolean[] seen = new boolean[1 << BITS];
            int twice = 0, before = 0, late = 0;
            long first = shownUs.isEmpty() ? 0 : shownUs.get(0);
            for (int i = 0; i < numbers.size(); i++) {
                int n = numbers.get(i);
                if (seen[n]) twice++;
                seen[n] = true;
                if (i > 0 && n < numbers.get(i - 1)) before++;
                if (Math.abs(shownUs.get(i) - first - n * 1_000_000L / FPS) > 20_000) late++;
            }
            List<Integer> missing = new ArrayList<>();
            for (int n = 0; n < frames; n++) if (!seen[n]) missing.add(n);
            if (!missing.isEmpty()) s.append(missing.size()).append(" pictures are missing: ").append(missing.subList(0, Math.min(20, missing.size()))
                    .toString().replaceAll("[\\[\\]]", "")).append("; ");
            if (twice > 0) s.append(twice).append(" pictures are there twice; ");
            if (before > 0) s.append(before).append(" pictures come too early in the order; ");
            if (late > 0) s.append(late).append(" pictures are more than 20 ms from their place; ");
            Double delay = null;
            for (int n = 1; n < frames / FPS; n++) {
                Double at = clicks.get(n);
                if (at == null) {
                    s.append("no click at ").append(n).append(" s; ");
                    continue;
                }
                double off = at - (right == null ? n * 1000.0 : right.clicks.get(n));
                if (delay == null) delay = off;
                if (Math.abs(off) > DELAY || Math.abs(off - delay) > MAY) s.append(String.format(Locale.US, "the click of %d s is off by %.0f ms, the first by %.0f; ", n, off, delay));
            }
            return s.length() == 0 ? null : s.toString();
        }

        @NonNull @Override public String toString() {
            double least = 0, most = 0;
            for (int n : clicks.keySet()) {
                least = Math.min(least, clicks.get(n) - n * 1000.0);
                most = Math.max(most, clicks.get(n) - n * 1000.0);
            }
            return String.format(Locale.US, "%d pictures, last %d; %d clicks, off by %.0f to %.0f ms", numbers.size(), numbers.isEmpty() ? -1 : numbers.get(numbers.size() - 1), clicks.size(), least, most);
        }
    }

    private interface Taken { void out(MediaCodec c, int buffer, MediaCodec.BufferInfo info); }

    private static Found look(File film) throws Exception {
        Found f = new Found();
        decode(film, "video/", (c, o, info) -> {
            try (Image im = c.getOutputImage(o)) {
                f.numbers.add(number(im));
                f.shownUs.add(info.presentationTimeUs);
            }
        });
        long[] quiet = {-RATE};
        decode(film, "audio/", (c, o, info) -> {
            MediaFormat is = c.getOutputFormat(o);
            int sides = is.getInteger(MediaFormat.KEY_CHANNEL_COUNT), rate = is.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            java.nio.ShortBuffer b = c.getOutputBuffer(o).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            for (int i = 0; i < info.size / 2 / sides; i++) {
                double ms = info.presentationTimeUs / 1000.0 + i * 1000.0 / rate;
                if (Math.abs(b.get(i * sides)) < 4000) continue;
                long at = Math.round(ms);
                if (at - quiet[0] > 200) f.clicks.putIfAbsent((int) Math.round(ms / 1000), ms);
                quiet[0] = at;
            }
        });
        return f;
    }

    private static int number(Image im) {
        Rect r = im.getCropRect();
        Image.Plane y = im.getPlanes()[0];
        int[] lit = new int[BITS + 2];
        for (int i = 0; i < lit.length; i++) {
            for (int q = 0; q < 9; q++) {
                int px = r.left + (left(i) + CELL / 2 + (q % 3 - 1) * 6) * r.width() / W, py = r.top + (top(i) + CELL / 2 + (q / 3 - 1) * 6) * r.height() / H;
                lit[i] += y.getBuffer().get(py * y.getRowStride() + px * y.getPixelStride()) & 255;
            }
        }
        assertTrue("the picture's fields can be told apart: " + lit[0] / 9 + " and " + lit[1] / 9, lit[0] - lit[1] > 9 * 80);
        int n = 0;
        for (int i = 0; i < BITS; i++) if (lit[i + 2] > (lit[0] + lit[1]) / 2) n |= 1 << i;
        return n;
    }

    private static void decode(File film, String kind, Taken each) throws Exception {
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        try {
            x.setDataSource(film.getPath());
            MediaFormat f = null;
            for (int i = 0; i < x.getTrackCount() && f == null; i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) continue;
                f = x.getTrackFormat(i);
                x.selectTrack(i);
            }
            assertTrue("the film has " + kind, f != null);
            if (kind.startsWith("video")) f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            c.configure(f, null, null, 0);
            c.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long moved = SystemClock.uptimeMillis();
            for (boolean fed = false; ; ) {
                if (SystemClock.uptimeMillis() - moved > 30_000) throw new AssertionError("the film stopped while it was read");
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    fed = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!fed) x.advance();
                }
                int o = c.dequeueOutputBuffer(info, 5000);
                if (o < 0) continue;
                moved = SystemClock.uptimeMillis();
                if (info.size > 0) each.out(c, o, info);
                c.releaseOutputBuffer(o, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
            }
        } finally {
            if (c != null) c.release();
            x.release();
        }
    }
}
