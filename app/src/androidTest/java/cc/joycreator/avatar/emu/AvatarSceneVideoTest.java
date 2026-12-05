package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneDraw;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.scene.SceneGeometry;
import cc.joycreator.avatar.scene.SceneMotion;
import cc.joycreator.avatar.scene.SceneToStudio;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.studio.StudioScene;

/**
 * Item 4: a scene sent to Studio keeps the room's camera, and Studio's own exporter makes a real video of it. Topps alone, 16:9, a 3 s
 * take; the camera lane is Wide, then at 1.5 s a cut to a kept shot 1.5 times closer. The scene goes to Studio the way the room's
 * export sheet sends it; the project is exported to a file by Studio's ExportManager. The file must have frames, the scene's shape,
 * and in it Topps must be 1.5 times taller after the cut than before, and sit where the camera puts him (worked out here from the
 * scene, the room's maths). {@code -e fault still} takes the keys off every layer before the export (the old, still send): it fails.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneVideoTest {

    @Test
    public void theScenesCameraReachesTheVideoFile() throws Exception {
        File out = Emu.dir("scene-video");
        StringBuilder log = new StringBuilder("scene video\n");
        Context c = Emu.ins().getTargetContext();

        Scene s = Scene.blank("emu-scene-video", "Emu video", null);
        s.shape("16:9");
        JSONObject topps = s.addCast("Topps", null, "topps");
        String tid = topps.optString("id");
        Map<String, Object> at = new HashMap<>();
        at.put("x", 960);
        at.put("y", 950);
        s.set(tid, at, "place");
        CharacterDoc doc = CharacterAssets.load(c, CharacterAssets.TOPPS);
        double[] box = cc.joycreator.avatar.studio.SolverPoser.restBox(doc, new cc.joycreator.avatar.studio.CharacterPictures(doc, null));
        SceneGeometry.Place p = SceneDraw.place(s, s.item(tid), box, doc.json.optJSONObject("settings"));
        double mx = (box[0] + box[2]) / 2 * p.k + p.tx, my = (box[1] + box[3]) / 2 * p.k + p.ty;
        JSONObject close = s.keepShot("Close", mx, my, 1.5);
        JSONArray lane = new JSONArray();
        lane.put(new JSONObject().put("t", 0).put("shot", "wide").put("ease", 0));
        lane.put(new JSONObject().put("t", 1.5).put("shot", close.optString("id")).put("ease", 0));
        s.doc.put("cam", lane);
        Map<String, Take> takes = new HashMap<>();
        Take t = new Take();
        t.n = 3 * Take.FPS;
        takes.put(tid, t);
        Map<String, JSONObject> chars = new HashMap<>();
        chars.put(tid, doc.json);
        File f = StudioScene.stash(c, SceneFile.write(s, takes, chars, new HashMap<>()).toString());

        // what the room's camera does, worked out here from the scene (SceneTest check 21 proves this equals the room's own drawing)
        Map<String, SceneToStudio.Cast> cast = new HashMap<>();
        cast.put(tid, new SceneToStudio.Cast(doc.w, doc.h, box, doc.json.optJSONObject("settings")));
        Map<String, Double> tl = new HashMap<>();
        tl.put(tid, 3.0);
        SceneMotion.Moving want = SceneMotion.bake(s, new HashMap<>(), cast, tl).layers.get(tid);
        long t1 = 700, t2 = 2300;
        double c1x = want.x.at(t1, want.cx), c1y = want.y.at(t1, want.cy), s1 = want.size.at(t1, want.height);
        double c2x = want.x.at(t2, want.cx), c2y = want.y.at(t2, want.cy), s2 = want.size.at(t2, want.height);
        log.append(String.format(Locale.ROOT, "room: at %d ms %.3f,%.3f h %.3f; at %d ms %.3f,%.3f h %.3f\n", t1, c1x, c1y, s1, t2, c2x, c2y, s2));
        assertEquals("the kept shot is 1.5 times closer", 1.5, s2 / s1, 0.01);

        Intent it = new Intent(c, FaditorEditorActivity.class).putExtra(RoomExportSheet.EXTRA_DROP_SCENE, f.getAbsolutePath());
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        try {
            FaditorProject proj = null;
            SpriteOverlayItem item = null;
            long end = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < end && item == null) {
                Emu.sleep(1500);
                Activity a = Emu.resumed();
                if (a == null) continue;
                proj = (FaditorProject) field(a, "project");
                if (proj == null) continue;
                for (SpriteOverlayItem i : proj.getTimeline().getSpriteOverlays()) if (i.isCharacter()) item = i;
            }
            assertNotNull("Topps arrived in Studio", item);
            Emu.sleep(2000);
            if ("still".equals(Emu.fault())) for (SpriteOverlayItem i : proj.getTimeline().getSpriteOverlays()) i.getKeyframes().copyFrom(new com.fadcam.ui.faditor.keyframe.KeyframeSet());
            // the preview reads these: the keys Studio got are the room's camera
            double p1 = item.animatedSizeFraction(item.getStartMs() + t1), p2 = item.animatedSizeFraction(item.getStartMs() + t2);
            log.append(String.format(Locale.ROOT, "studio keys: h %.3f then %.3f; x %.3f then %.3f\n", p1, p2,
                    item.animatedCenterX(item.getStartMs() + t1), item.animatedCenterX(item.getStartMs() + t2)));

            File video = export(c, proj, log);
            log.append("video ").append(video.getAbsolutePath()).append(' ').append(video.length()).append(" bytes\n");
            assertTrue("the video file was written", video.isFile() && video.length() > 1000);
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(video.getAbsolutePath());
                int w = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int h = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                String rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                if ("90".equals(rot) || "270".equals(rot)) {
                    int q = w;
                    w = h;
                    h = q;
                }
                long dur = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                String fc = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT);
                int frames = fc == null ? -1 : Integer.parseInt(fc);
                log.append(String.format(Locale.ROOT, "video %dx%d, %d ms, %d frames\n", w, h, dur, frames));
                assertTrue("the video has frames (" + frames + ")", frames >= 30);
                assertEquals("the video is as long as the scene (" + dur + " ms)", 3000, dur, 400);
                assertEquals("the video is the scene's shape, 16:9 (" + w + "x" + h + ")", 16 / 9.0, w / (double) h, 0.02);
                assertTrue("the video is a real size (" + w + "x" + h + ")", h >= 360);
                Bitmap a = r.getFrameAtTime(t1 * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                Bitmap b = r.getFrameAtTime(t2 * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                assertNotNull("a frame before the cut", a);
                assertNotNull("a frame after the cut", b);
                Emu.save(a, new File(out, "1-before-cut.png"));
                Emu.save(b, new File(out, "2-after-cut.png"));
                double[] ba = bright(a), bb = bright(b);
                assertNotNull("Topps is in the frame before the cut", ba);
                assertNotNull("Topps is in the frame after the cut", bb);
                log.append(String.format(Locale.ROOT, "Topps in the video: %.3f,%.3f h %.3f, then %.3f,%.3f h %.3f\n", ba[0], ba[1], ba[2], bb[0], bb[1], bb[2]));
                double grow = bb[2] / ba[2];
                // where his visible middle sits on his drawing (from the first frame), carried to the second by the room's camera
                double ox = (ba[0] - c1x) * (16 / 9.0) / s1, oy = (ba[1] - c1y) / s1;
                double e2x = c2x + ox * s2 * (9 / 16.0), e2y = c2y + oy * s2;
                log.append(String.format(Locale.ROOT, "grew %.3f (room 1.5); after the cut expected at %.3f,%.3f\n", grow, e2x, e2y));
                assertEquals("after the cut Topps is as much bigger in the video as the room's camera makes him (" + grow + ")", s2 / s1, grow, 0.1);
                assertEquals("after the cut Topps is across the video where the room's camera puts him", e2x, bb[0], 0.03);
                assertEquals("after the cut Topps is up the video where the room's camera puts him", e2y, bb[1], 0.03);
                assertEquals("Studio's preview keys are the room's camera too", s2 / s1, p2 / p1, 0.01);
            } finally {
                r.release();
            }
        } finally {
            Emu.closeSoon(sc, 15000);
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(out, "scene-video.txt"))) {
                o.write(log.toString().getBytes("UTF-8"));
            }
        }
    }

    /** The whole project through Studio's own exporter, on a thread with a looper (as the export service runs it). */
    private static File export(Context app, FaditorProject p, StringBuilder log) throws Exception {
        HandlerThread thread = new HandlerThread("scene-video-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<Exception> error = new AtomicReference<>();
        long t0 = System.currentTimeMillis();
        try {
            new Handler(thread.getLooper()).post(() -> {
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
            assertTrue("the export finishes in time", done.await(500, TimeUnit.SECONDS));
        } finally {
            thread.quitSafely();
        }
        log.append("export took ").append(System.currentTimeMillis() - t0).append(" ms\n");
        if (error.get() != null) throw error.get();
        assertNotNull("the export names its file", path.get());
        String q = path.get();
        if (q.startsWith("file://")) q = android.net.Uri.parse(q).getPath();
        File v = new File(q);
        if (!v.isFile() && q.startsWith("content://")) {                       // a folder the user chose: copy it out to read it
            v = new File(app.getCacheDir(), "scene-video.mp4");
            try (java.io.InputStream in = app.getContentResolver().openInputStream(android.net.Uri.parse(q));
                 java.io.FileOutputStream o = new java.io.FileOutputStream(v)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
        }
        return v;
    }

    /** The bright thing on the black frame (Topps): its middle (fractions of the width and height) and its height, or null. */
    private static double[] bright(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int[] col = new int[w], row = new int[h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int v = px[y * w + x];
                if (Math.max((v >> 16) & 255, Math.max((v >> 8) & 255, v & 255)) > 60) {
                    col[x]++;
                    row[y]++;
                }
            }
        int x0 = -1, x1 = -1, y0 = -1, y1 = -1;
        for (int x = 0; x < w; x++) if (col[x] >= 3) {
            if (x0 < 0) x0 = x;
            x1 = x;
        }
        for (int y = 0; y < h; y++) if (row[y] >= 3) {
            if (y0 < 0) y0 = y;
            y1 = y;
        }
        if (x0 < 0 || y0 < 0) return null;
        return new double[]{(x0 + x1 + 1) / 2.0 / w, (y0 + y1 + 1) / 2.0 / h, (y1 - y0 + 1) / (double) h};
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = f.get(o);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }
}
