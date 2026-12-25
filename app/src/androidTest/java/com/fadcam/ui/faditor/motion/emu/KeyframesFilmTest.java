package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LayerSplit;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Keyframes in the whole exported FILM look as they do in the paused preview: a film clip fading by its keys and cut in
 * two in the middle of the fade, a title whose only keys are its outline's, cut in two as the outline grows, and an
 * effect layer that fades in by keys and was moved afterwards.
 *
 * <p>The film itself, not a one-frame export: the film draws a title once and keeps it while nothing about it changes,
 * and the outline's keys were not looked at, so the exported outline froze at its first width.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class KeyframesFilmTest {
    private static final long[] TIMES = {400, 1500, 2700, 3400};

    @Test public void keyframesPlayInTheFilmAsInThePreview() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File still = new File(app.getCacheDir(), "motion-emu-keys-still.mp4");
        MotionFootageTransitionTest.film(still, 640, 360, 60, true);
        FaditorProject p = project(still);
        File dir = MotionEmu.dir("keyframes-film");
        File out = export(app, p);
        Bitmap[] film = new Bitmap[TIMES.length];
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(out.getAbsolutePath());
            for (int i = 0; i < film.length; i++) {
                Bitmap b = r.getFrameAtTime(TIMES[i] * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                assertNotNull("the film has a frame at " + TIMES[i], b);
                film[i] = MotionOrderParityTest.small(b);
                MotionEmu.save(film[i], new File(dir, "film-" + TIMES[i] + ".png"));
            }
        } finally {
            r.release();
        }
        StringBuilder log = new StringBuilder("keyframes-film:");
        boolean same = true;
        for (int i = 0; i < TIMES.length; i++) {
            Bitmap preview = MotionOrderParityTest.pausedPreview(app, p, TIMES[i]);
            MotionEmu.save(preview, new File(dir, "preview-" + TIMES[i] + ".png"));
            double all = MotionFootageTransitionTest.differs(preview, film[i]), title = inTitle(preview, film[i]);
            log.append(" at ").append(TIMES[i]).append(" ms preview vs film ").append(pct(all)).append("%, in the title ")
                    .append(pct(title)).append("%;");
            // One-pixel edges differ on 6.4 to 7.1 % of the title's band at every moment (edge smoothing, video compression);
            // the frozen outline came to 10 to 13 %.
            same &= all < 0.04 && title < 0.09;
            // The outline's own area. Not at 400 ms, where it is thinner than a pixel of these small pictures.
            int want = red(preview), got = red(film[i]);
            log.append(" outline ").append(want).append(" -> ").append(got).append(";");
            if (i > 0) same &= want > 500 && Math.abs(got - want) < want * 0.12;
        }
        MotionEmu.log(log.toString());
        assertTrue("the outline grows in the film: " + log, red(film[2]) > red(film[1]) * 3 / 2);
        assertTrue("the film shows what the paused preview showed: " + log, same);
    }

    private static FaditorProject project(File film) {
        FaditorProject p = new FaditorProject("motion-emu-keyframes-film");
        Timeline tl = p.getTimeline();
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(film), 2000);
            c.setOutPointMs(1900);
            c.setAudioMuted(true);
            tl.addClip(c);
        }
        tl.getClip(0).addOrUpdateOpacityKeyframe(0, 0.2f);
        tl.getClip(0).addOrUpdateOpacityKeyframe(1800, 1f);
        tl.splitAt(0, 900);

        TextOverlayItem t = new TextOverlayItem("KEYS", Color.WHITE, 0.5f, 0.82f, 0.24f, 0f);
        t.setLayerId("words");
        t.setTimeRange(0, 3800);
        t.setStrokeColorInt(Color.RED);
        t.getKeyframes().getOrCreate(TextOverlayItem.TRACK_STROKE_WIDTH).put(0, 0f, Easing.LINEAR);
        t.getKeyframes().getOrCreate(TextOverlayItem.TRACK_STROKE_WIDTH).put(3_000, 24f, Easing.LINEAR);
        TextOverlayItem right = LayerSplit.cut(t, 2_000, tl.getTotalDurationMs(), "keys-right");
        assertNotNull("the title is cut in two", right);
        tl.addTextOverlay(t);
        tl.addTextOverlay(right);
        tl.getOrCreateTrackFlags("words").zIndex = 9;

        AdjustmentLayer layer = new AdjustmentLayer();
        layer.setLayerId("adjustment");
        layer.setStartMs(0);
        layer.setDurationMs(1_800);
        layer.getFx().add("invert");
        KeyframeSet fade = new KeyframeSet();
        fade.getOrCreate(KeyframeSet.OPACITY).put(0, 0f, Easing.LINEAR);
        fade.getOrCreate(KeyframeSet.OPACITY).put(1_600, 1f, Easing.LINEAR);
        layer.setTransform(fade);
        layer.setStartMs(2_000);
        tl.addAdjustmentLayer(layer);
        tl.getOrCreateTrackFlags("adjustment").zIndex = 5;
        p.setTrueLayerOrder(true);
        return p;
    }

    /** The project through Studio's own film export (in one piece: joining parts needs FFmpeg, which this emulator cannot run). */
    static File export(Context app, FaditorProject p) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<Exception> error = new AtomicReference<>();
        // On the main thread, as in the app: from another one its progress cannot be read, nor a stall name itself.
            new Handler(android.os.Looper.getMainLooper()).post(() -> {
                ExportManager m = new ExportManager(app, SharedPreferencesManager.getInstance(app));
                m.setExportListener(new ExportManager.ExportListener() {
                    @Override public void onExportStarted(@NonNull String outputPath) {}
                    @Override public void onExportProgress(float progress) {}
                    @Override public void onExportProgressDetailed(float pr, int ii, int ic, long b, long e) {}
                    @Override public void onExportFinalizing() {}
                    @Override public void onChunkPhase(@NonNull String phase) {}
                    @Override public void onExportCompleted(@NonNull String outputPath, @NonNull ExportResult result) {
                        path.set(outputPath);
                        done.countDown();
                    }
                    @Override public void onExportError(@NonNull Exception e) {
                        error.set(e);
                        done.countDown();
                    }
                });
                m.export(p);
            });
            assertTrue("the film exports in time", done.await(600, TimeUnit.SECONDS));
        if (error.get() != null) throw error.get();
        String q = path.get().startsWith("file://") ? Uri.parse(path.get()).getPath() : path.get();
        File f = new File(q);
        if (!f.isFile()) {
            File kept = JoyFolderFilms.take(app, f.getName());
            if (kept != null) f = kept;
        }
        assertTrue("the exported film is a file: " + q, f.isFile() && f.length() > 0);
        return f;
    }

    /** {@link MotionFootageTransitionTest#differs} in the band the title stands in. */
    private static double inTitle(Bitmap a, Bitmap b) {
        int w = a.getWidth(), h = a.getHeight(), left = w / 5, top = Math.round(h * 0.68f);
        return MotionFootageTransitionTest.differs(Bitmap.createBitmap(a, left, top, w * 3 / 5, h - top),
                Bitmap.createBitmap(b, left, top, w * 3 / 5, h - top));
    }

    /** The outline's pixels: nothing else in these pictures is red. */
    private static int red(Bitmap b) {
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        int n = 0;
        for (int c : px) if (Color.red(c) > 150 && Color.green(c) < 90 && Color.blue(c) < 90) n++;
        return n;
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}
