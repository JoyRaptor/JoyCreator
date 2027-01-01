package com.fadcam.looks;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.Clock;
import androidx.media3.common.util.GlUtil;
import androidx.media3.effect.RgbMatrix;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultAssetLoaderFactory;
import androidx.media3.transformer.DefaultDecoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.common.collect.ImmutableList;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * For a real phone (tools/phone-queue/entries/stu-decodercut-note9.ps1): does its film decoder lose pictures 1 to 4 after a cut, and by
 * which road? Every H.264 decoder of the phone is asked three ways: bare, with no Media3; through Media3's player; through Media3's export.
 * On the cloud emulator its own decoder loses some of the first pictures of a clip, the software one none.
 *
 * <p>It only measures, and it calls nothing of Studio: no project, no editor, no screen, no sound. What it writes are films of its own in
 * the app's cache, folder TEST_decodercut; they go by their names when it ends and before it begins, the folder only when it is empty.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class DecoderCutPhoneTest {
    private static final int W = 640, H = 360, SIDE = 120, FPS = 30, LONG = 120, CUT = 75, B = 60, MOST = 8;
    private static final String AVC = MediaFormat.MIMETYPE_VIDEO_AVC;

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File dir = new File(app.getCacheDir(), "TEST_decodercut");
    private int asked, failed;

    private static void say(String s) { Log.i("decodercut", s); }

    private interface Way { void go() throws Exception; }

    /** A way that breaks says so and the next is asked all the same. */
    private void ask(String name, Way way) {
        asked++;
        try { way.go(); } catch (Throwable t) { failed++; say(name + ": NOT MEASURED, " + t); }
    }

    private boolean clean() {
        for (String s : new String[]{"A", "B"}) new File(dir, s + ".mp4").delete();
        for (int i = 0; i < MOST; i++) for (String s : new String[]{"whole-", "cut-"}) new File(dir, s + i + ".mp4").delete();
        dir.delete();
        return !dir.exists();
    }

    @Test public void whoLosesPictures() throws Exception {
        Assert.assertTrue("SOMETHING ELSE lies in " + dir + ": nothing done", clean());
        Assert.assertTrue("a folder of its own", dir.mkdirs());
        try {
            say("Android " + Build.VERSION.RELEASE + ", " + Build.HARDWARE);
            for (String film : new String[]{"A", "B"}) {
                make(film(film), film.equals("B"));
                int n = times(film(film)).size();
                say("own film " + film + ": " + n + " pictures of " + LONG + ", read: " + read(film(film), 0, 8));
                Assert.assertEquals("the test's own film " + film, LONG, n);
            }
            List<String> all = decoders();
            say("decoders: " + all + "; Media3 takes " + MediaCodecSelector.DEFAULT.getDecoderInfos(AVC, false, false).get(0).name);
            for (int k = 0; k < Math.min(all.size(), MOST); k++) {
                String d = all.get(k);
                int i = k;
                for (int ahead : new int[]{1, 5}) ask("bare " + d, () -> bare(d, ahead));
                for (int go = 1; go <= 2; go++) ask("player " + d, () -> player(d));
                ask("export " + d, () -> export(d, "whole-" + i, 0));
                ask("export " + d, () -> export(d, "cut-" + i, CUT));
            }
            say("DONE: " + asked + " asked, " + failed + " not measured");
        } finally {
            say("its files are gone: " + clean());
        }
        Assert.assertEquals("ways that could not be measured", 0, failed);
    }

    private File film(String name) { return new File(dir, name + ".mp4"); }

    private static List<String> decoders() {
        List<String> is = new ArrayList<>();
        for (MediaCodecInfo c : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (c.isEncoder() || !Arrays.asList(c.getSupportedTypes()).contains(AVC) || c.getName().endsWith(".secure")) continue;
            if (Build.VERSION.SDK_INT >= 29 && c.isAlias()) continue;
            is.add(c.getName());
        }
        return is;
    }

    private static MediaCodecSelector only(String decoder) {
        return (mime, secure, tunnel) -> {
            List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> is = new ArrayList<>();
            for (androidx.media3.exoplayer.mediacodec.MediaCodecInfo c : MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel)) if (c.name.equals(decoder)) is.add(c);
            return is;
        };
    }

    private static String lost(List<Integer> shown, int of) {
        List<Integer> no = new ArrayList<>();
        for (int i = 0; i < of; i++) if (!shown.contains(i)) no.add(i);
        return (of - no.size()) + " of " + of + (no.isEmpty() ? ", none lost" : ", LOST " + no);
    }

    // ── the three ways ───────────────────────────────────────────────────

    /** A surface whose pictures are taken as they come, on a thread of its own; {@code times} holds each one's time in ns. */
    private static final class Eye {
        final HandlerThread thread = new HandlerThread("decodercut");
        final List<Long> times = Collections.synchronizedList(new ArrayList<>());
        final Semaphore came = new Semaphore(0);
        final Handler on;
        SurfaceTexture texture;
        Surface surface;
        EGLDisplay display;
        EGLContext context;

        Eye() throws Exception {
            thread.start();
            on = new Handler(thread.getLooper());
            run(() -> {
                display = GlUtil.getDefaultEglDisplay();
                context = GlUtil.createEglContext(display);
                GlUtil.createFocusedPlaceholderEglSurface(context, display);
                texture = new SurfaceTexture(GlUtil.createExternalTexture());
                texture.setDefaultBufferSize(W, H);
                texture.setOnFrameAvailableListener(t -> { t.updateTexImage(); times.add(t.getTimestamp()); came.release(); }, on);
                surface = new Surface(texture);
            });
        }

        void run(Way way) throws Exception {
            CountDownLatch done = new CountDownLatch(1);
            AtomicReference<Throwable> trouble = new AtomicReference<>();
            on.post(() -> { try { way.go(); } catch (Throwable t) { trouble.set(t); } done.countDown(); });
            if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("the surface's thread does not answer");
            if (trouble.get() != null) throw new Exception(trouble.get());
        }

        void close() throws Exception {
            try { run(() -> { surface.release(); texture.release(); GlUtil.destroyEglContext(display, context); }); } finally { thread.quitSafely(); }
        }
    }

    /** Film B twice through one decoder, emptied between: {@code ahead} pictures are let go before the first is waited for. */
    private void bare(String decoder, int ahead) throws Exception {
        Eye eye = new Eye();
        MediaCodec codec = null;
        try {
            codec = MediaCodec.createByCodecName(decoder);
            for (int lap = 1; lap <= 2; lap++) {
                MediaExtractor x = new MediaExtractor();
                try {
                    x.setDataSource(film("B").getPath());
                    x.selectTrack(0);
                    if (lap == 1) {
                        MediaFormat f = x.getTrackFormat(0);
                        if (Build.VERSION.SDK_INT >= 29) f.setInteger("allow-frame-drop", 0);
                        codec.configure(f, eye.surface, null, 0);
                        codec.start();
                    } else codec.flush();
                    eye.times.clear();
                    eye.came.drainPermits();
                    int given = through(codec, x, ahead, eye.came);
                    Thread.sleep(300);
                    List<Integer> shown = new ArrayList<>();
                    for (long ns : new ArrayList<>(eye.times)) shown.add((int) Math.round(ns * FPS / 1e9));
                    say("bare " + decoder + ", " + ahead + " ahead, " + (lap == 1 ? "fresh" : "emptied and used again") + ": the decoder gave " + given + ", at the surface " + lost(shown, LONG));
                } finally { x.release(); }
            }
        } finally {
            if (codec != null) codec.release();
            eye.close();
        }
    }

    private static int through(MediaCodec codec, MediaExtractor x, int ahead, Semaphore came) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean fed = false;
        int given = 0, out = 0;
        for (long until = System.currentTimeMillis() + 60_000; ; ) {
            if (System.currentTimeMillis() > until) throw new AssertionError("not done in a minute, " + given + " pictures so far");
            int in = fed ? -1 : codec.dequeueInputBuffer(5000);
            if (in >= 0) {
                int n = x.readSampleData(codec.getInputBuffer(in), 0);
                fed = n < 0;
                codec.queueInputBuffer(in, 0, Math.max(n, 0), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                x.advance();
            }
            int o = codec.dequeueOutputBuffer(info, 5000);
            boolean last = o >= 0 && (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (o >= 0) {
                if (info.size > 0) { given++; out++; }
                codec.releaseOutputBuffer(o, info.size > 0);
            }
            while (out >= ahead || last && out > 0) { came.tryAcquire(500, TimeUnit.MILLISECONDS); out--; }
            if (last) return given;
        }
    }

    private MediaItem piece(String film, int pictures) {
        return new MediaItem.Builder().setUri(Uri.fromFile(film(film))).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(pictures * 1000L / FPS).build()).build();
    }

    /** A, then B, in Media3's player at its own pace: which pictures the player let go, and which of them came to the surface. */
    private void player(String decoder) throws Exception {
        Eye eye = new Eye();
        AtomicReference<ExoPlayer> is = new AtomicReference<>();
        AtomicReference<PlaybackException> trouble = new AtomicReference<>();
        AtomicReference<String> dropped = new AtomicReference<>("?");
        CountDownLatch done = new CountDownLatch(1);
        List<long[]> let = Collections.synchronizedList(new ArrayList<>());
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                ExoPlayer p = new ExoPlayer.Builder(app, new DefaultRenderersFactory(app).setMediaCodecSelector(only(decoder))).build();
                is.set(p);
                p.addListener(new Player.Listener() {
                    @Override public void onPlaybackStateChanged(int state) {
                        if (state != Player.STATE_ENDED) return;
                        DecoderCounters c = p.getVideoDecoderCounters();
                        if (c != null) { c.ensureUpdated(); dropped.set(c.droppedBufferCount + " dropped as late, " + c.skippedOutputBufferCount + " skipped"); }
                        done.countDown();
                    }

                    @Override public void onPlayerError(PlaybackException e) { trouble.set(e); done.countDown(); }
                });
                p.setVideoFrameMetadataListener((us, ns, format, media) -> let.add(new long[]{us, ns}));
                p.setVideoSurface(eye.surface);
                p.setMediaItems(Arrays.asList(piece("A", CUT), piece("B", B)));
                p.prepare();
                p.play();
            });
            if (!done.await(60, TimeUnit.SECONDS)) throw new AssertionError("the player was not done in a minute");
            if (trouble.get() != null) throw trouble.get();
            Thread.sleep(300);
            List<Long> came = new ArrayList<>(eye.times);
            List<Integer> letA = new ArrayList<>(), letB = new ArrayList<>(), cameA = new ArrayList<>(), cameB = new ArrayList<>();
            boolean second = false;
            long had = -1;
            for (long[] l : new ArrayList<>(let)) {
                if (l[0] < had) second = true;      // each clip's times begin at 0 again
                had = l[0];
                int n = (int) Math.round(l[0] * FPS / 1e6);
                if (!second && n >= CUT) { second = true; }
                if (second && n >= CUT) n -= CUT;   // or they go on through the cut
                (second ? letB : letA).add(n);
                if (came.contains(l[1])) (second ? cameB : cameA).add(n);
            }
            say("player " + decoder + ": A let go " + lost(letA, CUT) + "; after the cut B let go " + lost(letB, B) + "; at the surface A " + lost(cameA, CUT)
                    + "; B " + lost(cameB, B) + "; " + came.size() + " came in all; " + dropped.get());
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { if (is.get() != null) is.get().release(); });
            eye.close();
        }
    }

    /** Media3's export, the pictures through the graphics chip as Studio's go: B alone ({@code cut} 0), or A and then B. */
    private void export(String decoder, String name, int cut) throws Exception {
        File out = film(name);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> trouble = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            EditedMediaItemSequence.Builder film = new EditedMediaItemSequence.Builder();
            RgbMatrix same = (us, hdr) -> new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
            for (MediaItem m : cut > 0 ? Arrays.asList(piece("A", cut), piece("B", B)) : Collections.singletonList(piece("B", B)))
                film.addItem(new EditedMediaItem.Builder(m).setRemoveAudio(true).setEffects(new Effects(ImmutableList.of(), ImmutableList.<Effect>of(same))).build());
            new Transformer.Builder(app).setAssetLoaderFactory(new DefaultAssetLoaderFactory(app,
                    new DefaultDecoderFactory.Builder(app).setMediaCodecSelector(only(decoder)).build(), Clock.DEFAULT, null))
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition c, ExportResult r) { done.countDown(); }

                        @Override public void onError(Composition c, ExportResult r, ExportException x) { trouble.set(x); done.countDown(); }
                    }).build().start(new Composition.Builder(film.build()).build(), out.getAbsolutePath());
        });
        if (!done.await(120, TimeUnit.SECONDS)) throw new AssertionError("not exported in two minutes");
        if (trouble.get() != null) throw trouble.get();
        List<Integer> there = new ArrayList<>();
        for (long us : times(out)) there.add((int) Math.round(us * FPS / 1e6));
        int near = 0;
        while (near < there.size() && there.get(near) < cut) near++;
        say("export " + decoder + ", " + (cut > 0 ? "A then B, cut at " + cut : "B alone") + ": " + lost(there, cut + B) + "; round the start of B: " + read(out, Math.max(0, near - 3), 11));
    }

    // ── the films ────────────────────────────────────────────────────────

    private static List<Long> times(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Long> at = new ArrayList<>();
        try {
            x.setDataSource(f.getPath());
            for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) { x.selectTrack(i); break; }
            for (; x.getSampleTime() >= 0; x.advance()) at.add(x.getSampleTime());
        } finally { x.release(); }
        Collections.sort(at);
        return at;
    }

    /** What the pictures show: "75=B0" is picture 75 by its time, and it is the first one of film B. */
    private static String read(File f, int from, int n) throws Exception {
        List<Long> at = times(f);
        StringBuilder s = new StringBuilder();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            for (int i = from; i < Math.min(from + n, at.size()); i++) {
                s.append(s.length() > 0 ? " " : "").append(Math.round(at.get(i) * FPS / 1e6)).append('=').append(read(r.getFrameAtIndex(i)));
            }
        } finally { r.release(); }
        return s.toString();
    }

    private static String read(Bitmap picture) {
        if (picture == null) return "none";
        Bitmap b = picture.copy(Bitmap.Config.ARGB_8888, false);
        if (b.getWidth() != W || b.getHeight() != H) return b.getWidth() + "x" + b.getHeight();
        double a = left(b, 130, 230, false), other = left(b, 30, 115, true);
        if (a >= 0 && other < 0) return String.format(Locale.US, "A%.0f", (a - 20) / 2);
        if (other >= 0 && a < 0) return String.format(Locale.US, "B%.0f", (460 - other) / 2);
        return "?";
    }

    private static double left(Bitmap b, int top, int bottom, boolean blue) {
        int first = -1, last = -1;
        int[] col = new int[bottom - top];
        for (int x = 0; x < W; x++) {
            b.getPixels(col, 0, 1, x, top, 1, bottom - top);
            int n = 0;
            for (int p : col) if ((blue ? Color.blue(p) - Color.red(p) : Color.red(p) - Color.blue(p)) > 60) n++;
            if (n > col.length / 2) { if (first < 0) first = x; last = x; }
        }
        return first < 0 || last - first < 100 || last - first > 140 ? -1 : (first + last + 1) / 2.0 - SIDE / 2.0;
    }

    /** Grey bars, and a block that tells the picture's number: orange, 2 pixels to the right each picture, or blue, higher up and to the left. */
    private static void paint(Image im, int frame, boolean blue) {
        int left = blue ? 460 - 2 * frame : 20 + 2 * frame, top = blue ? 20 : 120;
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = im.getPlanes()[p];
            ByteBuffer b = plane.getBuffer();
            int step = p == 0 ? 1 : 2;
            for (int y = 0; y < H / step; y++) for (int x = 0; x < W / step; x++) {
                int px = x * step, py = y * step;
                boolean in = px >= left && px < left + SIDE && py >= top && py < top + SIDE;
                int v = in ? (p == 0 ? (blue ? 88 : 148) : p == 1 ? (blue ? 200 : 60) : blue ? 100 : 180) : p == 0 ? (px % 40 < 10 ? 110 : 64) : 128;
                b.put(y * plane.getRowStride() + x * plane.getPixelStride(), (byte) v);
            }
        }
    }

    /** By Android's own software encoder: the phone's chip may want its pictures laid out another way. */
    private static MediaCodec encoder() throws Exception {
        for (MediaCodecInfo c : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (c.isEncoder() && Arrays.asList(c.getSupportedTypes()).contains(AVC) && (c.getName().startsWith("c2.android.") || c.getName().startsWith("OMX.google."))) return MediaCodec.createByCodecName(c.getName());
        }
        return MediaCodec.createEncoderByType(AVC);
    }

    private static void make(File out, boolean blue) throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(AVC, W, H);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec encoder = encoder();
        MediaMuxer muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1;
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long until = System.currentTimeMillis() + 120_000;
            for (int sent = 0; ; ) {
                if (System.currentTimeMillis() > until) throw new AssertionError("the test's film was not made in two minutes");
                int in = sent <= LONG ? encoder.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    long at = sent * 1_000_000L / FPS;
                    if (sent < LONG) {
                        paint(encoder.getInputImage(in), sent, blue);
                        encoder.queueInputBuffer(in, 0, W * H * 3 / 2, at, 0);
                    } else encoder.queueInputBuffer(in, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    sent++;
                }
                int o = encoder.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) muxer.writeSampleData(track, encoder.getOutputBuffer(o), info);
                    encoder.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
        } finally {
            encoder.release();
            if (track >= 0) muxer.stop();
            muxer.release();
        }
    }
}
