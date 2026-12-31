package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.common.collect.ImmutableList;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE walk, the finished film at a cut (STU-framewrong): the same two clips (A 0 to 2500, B 0 to 2000) exported twice by Studio and
 * once by a bare Media3 Transformer with nothing of ours in it. Of every film: how many pictures it has, the times where one is
 * missing, and which picture stands where round the cut. The films themselves lie beside the pictures, to be read on a PC. On the
 * emulator only its software decoder keeps every picture; a phone is asked by tools/phone-queue/entries/stu-framewrong-note9.ps1.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmCutTest {
    private static final int CUT = 75, ALL = 135;

    private StateWalkMaskHand h;
    /** The emulator's decoder, which Media3 and Studio take there, loses four of the first pictures of every clip (run 52999094643). */
    private final boolean emulators = decoders().stream().anyMatch(d -> d.contains("goldfish"));

    @Test public void theFilmHasEveryPictureAtTheCut() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-film-cut")) {
            h = hand;
            StateWalkEditHand e = new StateWalkEditHand(h);
            new StateWalkShapeHand(h).ownFilms();
            h.open(StateWalkShapeHand.films("the film at a cut", "A2500 B2000"));
            h.letGo();
            for (char f : new char[]{'A', 'B'}) h.look.step("own-" + f, () -> {
                File at = own(f);
                keep(Uri.fromFile(at), "own-" + f);
                List<Long> times = times(at);
                h.look.info("own film " + f + ": " + times.size() + " pictures" + gaps(times));
            });
            // The bare ones first: whatever they lose, Studio's export has no part in.
            h.look.step("bare-whole-B", () -> reads("bare-whole-B", bare("bare-whole-B", ImmutableList.of(MediaItem.fromUri(Uri.fromFile(own('B'))))), 0, StateWalkShapeHand.LONG * 30 / 1000));
            h.look.step("bare-cut", () -> reads("bare-cut", bare("bare-cut", ImmutableList.of(piece('A', 2500), piece('B', 2000))), CUT, ALL));
            for (String d : decoders()) {
                h.look.step("android-" + d, () -> { decoded(d, 1); decoded(d, 5); });
                h.look.step("bare-" + d, () -> reads("bare-" + d, bare("bare-" + d, ImmutableList.of(piece('A', 2500), piece('B', 2000)), d), CUT, ALL));
            }
            for (int i = 1; i <= 1; i++) {
                String name = "studio-" + i;
                h.look.step(name, () -> reads(name, keep(Uri.parse(e.exportFilm(name)), name), CUT, ALL));
            }
            // A single frame is taken from a small film of its own: that film is kept and read too.
            for (long at : new long[]{2600, 3000}) h.look.step("single-" + at, () -> {
                e.see(at, "single-" + at);
                Bitmap saved = e.picture(small("single-" + at, () -> e.exportFrame("single-" + at, false)), "single-" + at);
                StateWalkShapeHand.Frame is = StateWalkShapeHand.read(saved), due = new StateWalkShapeHand.Frame('B', Math.round((at - 2500) * 30 / 1000.0));
                h.look.info("single frame at " + at + ": " + is + ", due " + due);
                if (emulators && at < 2900 && is.film == 'B') {
                    h.look.info("SKIPPED: whether the single frame at " + at + " is the very one: the emulator's own decoder loses pictures there; on a phone it is asked");
                    return;
                }
                if (!is.is(due, 0.6)) throw new AssertionError("the single frame at " + at + " is " + is + ", due " + due);
            });
            h.end();
        }
    }

    private interface Saved { String as() throws Exception; }

    /** The small film a single frame is taken from is deleted at once; held open while it is made, it can still be read. */
    private String small(String name, Saved saved) throws Exception {
        File dir = new File(Look.app().getCacheDir(), "faditor_export");
        java.util.Set<String> old = new java.util.HashSet<>(java.util.Arrays.asList(dir.list() == null ? new String[0] : dir.list()));
        AtomicReference<java.io.FileInputStream> held = new AtomicReference<>();
        boolean[] over = {false};
        Thread watch = new Thread(() -> {
            while (!over[0] && held.get() == null) {
                String[] now = dir.list();
                if (now != null) for (String n : now) if (n.startsWith("frame_") && n.endsWith(".mp4") && !old.contains(n)) {
                    try { held.set(new java.io.FileInputStream(new File(dir, n))); } catch (java.io.IOException gone) { /* the next look */ }
                }
                android.os.SystemClock.sleep(5);
            }
        });
        watch.start();
        String as;
        try { as = saved.as(); } finally { over[0] = true; watch.join(); }
        if (held.get() == null) { h.look.info(name + ": its small film was not caught"); return as; }
        File out = new File(h.look.dir, name + "-small.mp4");
        try (java.io.FileInputStream in = held.get(); FileOutputStream o = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        StringBuilder said = new StringBuilder();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(out.getPath());
            List<Long> times = times(out);
            for (int i = 0; i < times.size(); i++) {
                StateWalkShapeHand.Frame is = StateWalkShapeHand.read(r.getFrameAtIndex(i));
                said.append(' ').append(ms(times.get(i))).append('=').append(is.film).append(Math.round(is.number));
            }
        } finally { r.release(); }
        h.look.info(name + ", its small film:" + said);
        return as;
    }

    private static File own(char film) { return new File(Look.app().getFilesDir(), "TEST_walk_shape_" + film + "2.mp4"); }

    private static MediaItem piece(char film, long ms) {
        return new MediaItem.Builder().setUri(Uri.fromFile(own(film))).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(ms).build()).build();
    }

    private static List<String> decoders() {
        List<String> is = new ArrayList<>();
        for (android.media.MediaCodecInfo c : new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!c.isEncoder() && java.util.Arrays.asList(c.getSupportedTypes()).contains("video/avc")) is.add(c.getName());
        }
        return is;
    }

    /**
     * B through Android's own decoder onto a surface, no Media3 at all: which pictures the decoder gave, and which came out at the
     * surface. {@code ahead} pictures are let go before the first of them is waited for (Media3 lets several go).
     */
    private void decoded(String decoder, int ahead) throws Exception {
        android.os.HandlerThread thread = new android.os.HandlerThread("frames");
        thread.start();
        java.util.concurrent.Semaphore came = new java.util.concurrent.Semaphore(0);
        android.graphics.SurfaceTexture texture = new android.graphics.SurfaceTexture(false);
        texture.setDefaultBufferSize(StateWalkFilmMaker.W, StateWalkFilmMaker.H);
        texture.setOnFrameAvailableListener(s -> came.release(), new android.os.Handler(thread.getLooper()));
        android.view.Surface surface = new android.view.Surface(texture);
        android.opengl.EGLDisplay display = androidx.media3.common.util.GlUtil.getDefaultEglDisplay();
        android.opengl.EGLContext context = androidx.media3.common.util.GlUtil.createEglContext(display);
        androidx.media3.common.util.GlUtil.createFocusedPlaceholderEglSurface(context, display);
        texture.attachToGLContext(androidx.media3.common.util.GlUtil.createExternalTexture());
        MediaExtractor x = new MediaExtractor();
        android.media.MediaCodec codec = android.media.MediaCodec.createByCodecName(decoder);
        List<Integer> given = new ArrayList<>(), shown = new ArrayList<>();
        try {
            x.setDataSource(own('B').getPath());
            x.selectTrack(0);
            android.media.MediaFormat format = x.getTrackFormat(0);
            if (android.os.Build.VERSION.SDK_INT >= 29) format.setInteger("allow-frame-drop", 0);
            codec.configure(format, surface, null, 0);
            codec.start();
            android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
            boolean fed = false;
            int out = 0;
            for (long until = System.currentTimeMillis() + 60_000; ; ) {
                if (System.currentTimeMillis() > until) throw new AssertionError(decoder + " was not done in a minute");
                int in = fed ? -1 : codec.dequeueInputBuffer(5000);
                if (in >= 0) {
                    int n = x.readSampleData(codec.getInputBuffer(in), 0);
                    fed = n < 0;
                    codec.queueInputBuffer(in, 0, Math.max(n, 0), fed ? 0 : x.getSampleTime(), fed ? android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int o = codec.dequeueOutputBuffer(info, 5000);
                boolean last = o >= 0 && (info.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (o >= 0) {
                    if (info.size > 0) { given.add((int) Math.round(info.presentationTimeUs * 30 / 1e6)); out++; }
                    codec.releaseOutputBuffer(o, info.size > 0);
                }
                while (out >= ahead || last && out > 0) {
                    if (came.tryAcquire(500, TimeUnit.MILLISECONDS)) { texture.updateTexImage(); shown.add((int) Math.round(texture.getTimestamp() * 30 / 1e9)); }
                    out--;
                }
                if (last) break;
            }
        } finally {
            codec.release();
            x.release();
            surface.release();
            texture.release();
            androidx.media3.common.util.GlUtil.destroyEglContext(display, context);
            thread.quitSafely();
        }
        List<Integer> lost = new ArrayList<>();
        for (int i = 0; i < StateWalkShapeHand.LONG * 30 / 1000; i++) if (!shown.contains(i)) lost.add(i);
        h.look.info("android alone, " + decoder + ", " + ahead + " ahead: the decoder gave " + given.size() + ", at the surface " + shown.size() + ", lost " + lost);
    }

    /** The film, copied beside the pictures. */
    private File keep(Uri film, String name) throws Exception {
        File out = new File(h.look.dir, name + ".mp4");
        try (InputStream in = film.getScheme() == null ? new java.io.FileInputStream(film.getPath()) : Look.app().getContentResolver().openInputStream(film);
             FileOutputStream o = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        return out;
    }

    private File bare(String name, List<MediaItem> pieces) throws Exception { return bare(name, pieces, null); }

    /** With only the decoder of this name, or with the one Media3 takes. */
    private File bare(String name, List<MediaItem> pieces, String decoder) throws Exception {
        File out = new File(h.look.dir, name + ".mp4");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> trouble = new AtomicReference<>();
        Look.main(() -> {
            EditedMediaItemSequence.Builder film = new EditedMediaItemSequence.Builder();
            for (MediaItem m : pieces) film.addItem(new EditedMediaItem.Builder(m).setRemoveAudio(true).setEffects(new Effects(ImmutableList.of(),
                    ImmutableList.<Effect>of(new RgbFilterNone()))).build());
            Transformer.Builder made = new Transformer.Builder(Look.app());
            if (decoder != null) made.setAssetLoaderFactory(new androidx.media3.transformer.DefaultAssetLoaderFactory(Look.app(),
                    new androidx.media3.transformer.DefaultDecoderFactory.Builder(Look.app()).setMediaCodecSelector((mime, secure, tunnel) -> {
                        List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> is = new ArrayList<>();
                        for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo c : androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel)) if (c.name.equals(decoder)) is.add(c);
                        return is;
                    }).build(), androidx.media3.common.util.Clock.DEFAULT, null));
            made.addListener(new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) { done.countDown(); }

                @Override public void onError(Composition c, ExportResult r, ExportException x) { trouble.set(x); done.countDown(); }
            }).build().start(new Composition.Builder(film.build()).build(), out.getAbsolutePath());
        });
        if (!done.await(300, TimeUnit.SECONDS)) throw new AssertionError(name + " was not finished in five minutes");
        if (trouble.get() != null) throw trouble.get();
        return out;
    }

    /** Says what the film holds, and fails when a picture's time is empty or another picture stands there. */
    private void reads(String name, File film, int cut, int all) throws Exception {
        List<Long> times = times(film);
        h.look.info(name + ": " + times.size() + " pictures of " + all + ", " + ms(times.get(0)) + " to " + ms(times.get(times.size() - 1)) + gaps(times));
        StringBuilder near = new StringBuilder();
        for (int i = 0; i < times.size(); i++) {
            double n = times.get(i) * 30 / 1e6;
            if (Math.abs(n - cut) > 12) continue;
            near.append(' ').append(ms(times.get(i)));
        }
        h.look.info(name + ", the times round " + cut + ":" + near);
        List<String> wrong = new ArrayList<>();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(film.getPath());
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < times.size(); i++) {
                int n = (int) Math.round(times.get(i) * 30 / 1e6);
                if (Math.abs(n - cut) > 12) continue;
                Bitmap b = r.getFrameAtIndex(i);
                StateWalkShapeHand.Frame is = StateWalkShapeHand.read(b);
                StateWalkShapeHand.Frame due = cut > 0 && n < cut ? new StateWalkShapeHand.Frame('A', n) : new StateWalkShapeHand.Frame('B', n - cut);
                said.append(" ").append(n).append("=").append(is.film).append(Math.round(is.number));
                if (!is.is(due, 0.6)) wrong.add(ms(times.get(i)) + " shows " + is + ", due " + due);
            }
            h.look.info(name + ", what stands there:" + said);
        } finally { r.release(); }
        if (times.size() != all) wrong.add(times.size() + " pictures of " + all);
        if (wrong.isEmpty()) return;
        if (emulators && !name.equals("bare-OMX.google.h264.decoder")) {
            h.look.info("SKIPPED: " + name + ", whether every picture is there: the emulator's own decoder loses some; on a phone it is asked. Lost here: " + wrong);
            return;
        }
        throw new AssertionError(name + ": " + wrong);
    }

    private static String ms(long us) { return String.format(Locale.US, "%.1f", us / 1000.0); }

    private static String gaps(List<Long> times) {
        StringBuilder s = new StringBuilder(", missing between:");
        int had = s.length();
        for (int i = 1; i < times.size(); i++) if (times.get(i) - times.get(i - 1) > 45_000) s.append(' ').append(ms(times.get(i - 1))).append('-').append(ms(times.get(i)));
        return s.length() == had ? ", none missing between" : s.toString();
    }

    private static List<Long> times(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Long> at = new ArrayList<>();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).startsWith("video/")) { x.selectTrack(i); break; }
            }
            for (; x.getSampleTime() >= 0; x.advance()) at.add(x.getSampleTime());
        } finally { x.release(); }
        Collections.sort(at);
        return at;
    }

    /** Changes nothing, but keeps the pictures going through the graphics chip, as Studio's do. */
    private static final class RgbFilterNone implements androidx.media3.effect.RgbMatrix {
        @Override public float[] getMatrix(long us, boolean hdr) { return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}; }
    }
}
