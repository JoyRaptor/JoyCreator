package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.timeline.FrameGrid;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-8c, frames by deep zoom (owner, 12-15: zoomed in far enough the timeline shows single frames, frame accurate;
 * no frame-step buttons), in the real editor: a TEST film whose block moves every frame, the timeline zoomed all the
 * way in, the playhead dragged slowly. Every place it stops is the start of one of the film's real frames (read from
 * the file here, apart from the app), it walks forward frame by frame, and the paused preview there is the export's
 * frame at that moment. Pictures of the timeline and the preview are kept for a look.
 *
 * <p>Fails first on the code before it: the zoom stopped at 8 and the playhead stopped wherever the finger was.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioFrameZoomTest {

    @Test public void zoomedInThePlayheadLandsOnWholeFrames() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "TEST_framezoom_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 90);
        long[] pts = framesOf(film);
        assertTrue("the TEST film has its frames (" + pts.length + ")", pts.length >= 80);

        FaditorProject p = new FaditorProject("motion-emu-framezoom");
        Clip c = new Clip(Uri.fromFile(film), 3000);
        c.setOutPointMs(2900);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        File dir = MotionEmu.dir("framezoom");
        StringBuilder log = new StringBuilder();

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> MotionOrderParityTest.seek(ed.get(), 600));
            Thread.sleep(1500);
            EditorTimelineView tl = ed.get().findViewById(R.id.editor_timeline_view);
            float maxZoom = (float) staticField(EditorTimelineView.class, "MAX_ZOOM");
            MotionEmu.ins().runOnMainSync(() -> zoomTo(tl, maxZoom));
            Thread.sleep(3000);                         // the film's frame times are read in the background
            MotionEmu.ins().runOnMainSync(tl::invalidate);
            Thread.sleep(800);
            MotionEmu.save(viewShot(tl), new File(dir, "timeline-zoomed.png"));

            // A slow drag: 40 moves of 30 px.
            Set<Long> stops = new LinkedHashSet<>();
            List<Long> off = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                MotionEmu.ins().runOnMainSync(() -> invoke(tl, "scrubPlayheadBy", new Class<?>[]{float.class}, 30f));
                long ms = (long) field(tl, "playheadPositionMs");
                stops.add(ms);
                // The start of the frame on screen at that moment, worked out here from the file's own frames.
                long frame = FrameGrid.snap(pts, ms, 0, 0, 1f);
                if (frame != ms) off.add(ms);
            }
            MotionEmu.ins().runOnMainSync(() -> {
                Object l = field(tl, "listener");
                invoke(l, "onPlayheadDragFinished", new Class<?>[0]);
            });
            long rest = (long) field(tl, "playheadPositionMs");
            Thread.sleep(6000);                         // the frames' own pictures come in the background
            MotionEmu.ins().runOnMainSync(tl::invalidate);
            Thread.sleep(800);
            MotionEmu.save(viewShot(tl), new File(dir, "timeline-pictures.png"));
            log.append("zoom ").append(maxZoom).append(", stops ").append(stops).append(", off a frame start ").append(off)
                    .append('\n');
            MotionEmu.save(viewShot(tl), new File(dir, "timeline-after-drag.png"));

            Bitmap preview = null, last = null;
            for (int i = 0; i < 8 && preview == null; i++) {
                Thread.sleep(1200);
                Bitmap now = MotionOrderParityTest.small(previewShot(ed.get()));
                if (last != null && MotionFootageTransitionTest.differs(now, last) < 0.002) preview = now;
                last = now;
            }
            if (preview == null) preview = last;
            Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p, rest));
            int k = FrameGrid.frameAt(pts, rest * 1000L);
            Bitmap before = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p,
                    FrameGrid.frameStartMs(pts[Math.max(0, k - 1)], 0, 0, 1f)));
            MotionEmu.save(preview, new File(dir, "preview.png"));
            MotionEmu.save(export, new File(dir, "export.png"));
            double mismatch = MotionFootageTransitionTest.differs(preview, export);
            double frameMatters = MotionFootageTransitionTest.differs(export, before);
            log.append("rest ").append(rest).append(" ms (frame ").append(k).append("): preview vs export ")
                    .append(Math.round(mismatch * 10000) / 100.0).append("%, export vs the frame before ")
                    .append(Math.round(frameMatters * 10000) / 100.0).append("%\n");
            MotionEmu.log("framezoom: " + log.toString().replace('\n', ' '));

            assertTrue("every stop is the start of a real frame: " + log, off.isEmpty());
            assertTrue("the slow drag walked through several frames: " + log, stops.size() >= 3);
            assertTrue("the sanity case: one frame differs from the next: " + log, frameMatters > 0.01);
            assertTrue("the paused preview is the export's frame there: " + log, mismatch < 0.03);
        }
    }

    /** The film's frame times (us), straight from the file. */
    private static long[] framesOf(File f) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(f.getAbsolutePath());
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) { ex.selectTrack(i); break; }
        }
        long[] buf = new long[1024];
        int n = 0;
        while (ex.getSampleTime() >= 0 && n < buf.length) {
            buf[n++] = ex.getSampleTime();
            if (!ex.advance()) break;
        }
        ex.release();
        return FrameGrid.sortedUnique(buf, n);
    }

    private static void zoomTo(EditorTimelineView tl, float zoom) {
        try {
            Field z = EditorTimelineView.class.getDeclaredField("zoomLevel");
            z.setAccessible(true);
            z.setFloat(tl, zoom);
            invoke(tl, "updateDpPerSecond", new Class<?>[0]);
            invoke(tl, "computeRects", new Class<?>[0]);
            invoke(tl, "centerPlayhead", new Class<?>[0]);
            tl.invalidate();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not zoom the timeline", e);
        }
    }

    /**
     * The paused picture: the GL preview when it draws (effects on), else the player's own view under it. A plain clip
     * with no effects shows through the player, and the GL view is then empty.
     */
    private static Bitmap previewShot(FaditorEditorActivity a) {
        Bitmap fx = viewShot(a.findViewById(R.id.fx_preview_view));
        Bitmap pv = viewShot(a.findViewById(R.id.player_view));
        return spread(fx) >= spread(pv) ? fx : pv;
    }

    /** How much a picture varies (0 for a flat one). */
    private static double spread(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 64, 36, true);
        double sum = 0, sq = 0;
        int n = 0;
        for (int y = 0; y < 36; y++) for (int x = 0; x < 64; x++) {
            int v = s.getPixel(x, y);
            double l = ((v >> 16) & 255) + ((v >> 8) & 255) + (v & 255);
            sum += l; sq += l * l; n++;
        }
        double m = sum / n;
        return sq / n - m * m;
    }

    private static Bitmap viewShot(View v) {
        int[] at = new int[2], size = new int[2];
        MotionEmu.ins().runOnMainSync(() -> {
            v.getLocationOnScreen(at);
            size[0] = v.getWidth();
            size[1] = v.getHeight();
        });
        Bitmap screen = MotionEmu.ins().getUiAutomation().takeScreenshot();
        int w = Math.min(size[0], screen.getWidth() - at[0]), h = Math.min(size[1], screen.getHeight() - at[1]);
        return Bitmap.createBitmap(screen, Math.max(0, at[0]), Math.max(0, at[1]), Math.max(1, w), Math.max(1, h));
    }

    private static Object staticField(Class<?> c, String name) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static Object field(Object o, String name) {
        try {
            Class<?> c = o.getClass();
            while (c != null) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    Object[] v = new Object[1];
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return f.get(o);
                    MotionEmu.ins().runOnMainSync(() -> {
                        try { v[0] = f.get(o); } catch (IllegalAccessException e) { throw new RuntimeException(e); }
                    });
                    return v[0];
                } catch (NoSuchFieldException e) {
                    c = c.getSuperclass();
                }
            }
            throw new NoSuchFieldException(name);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("no field " + name, e);
        }
    }

    private static Object invoke(Object o, String name, Class<?>[] types, Object... args) {
        try {
            Class<?> c = o.getClass();
            while (c != null) {
                try {
                    Method m = c.getDeclaredMethod(name, types);
                    m.setAccessible(true);
                    return m.invoke(o, args);
                } catch (NoSuchMethodException e) {
                    for (Class<?> in : c.getInterfaces()) {
                        try {
                            Method m = in.getDeclaredMethod(name, types);
                            return m.invoke(o, args);
                        } catch (NoSuchMethodException ignored) { }
                    }
                    c = c.getSuperclass();
                }
            }
            throw new NoSuchMethodException(name);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}
