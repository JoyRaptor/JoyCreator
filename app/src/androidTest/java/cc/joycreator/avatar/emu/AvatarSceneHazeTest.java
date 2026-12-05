package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneMotion;
import cc.joycreator.avatar.scene.SceneToStudio;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.studio.StudioScene;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStage;
import cc.joycreator.avatar.ui.SceneStore;

/**
 * Haze and a backdrop in the scene's video (AVA-1 scenes, part 3, item 1). A scene on the Meadow set with the haze turned full up and
 * two objects of one flat colour, one far back on the floor (the air covers it) and one near (nothing covers it). The room draws that
 * scene on its own stage and the frame is grabbed off the glass: that is the room's own picture. The same scene goes to Studio, which
 * exports it to a real file, and a frame is read from it. Compared in the frame's own fractions: the middle of each object, and a few
 * patches of the set where no object stands. The far object must take the haze as the room draws it (within {@link #TOL} per colour
 * channel; the video's colour comes through a lossy codec), the near one must stay its own colour, the backdrop must be the room's.
 * {@code -e fault nohaze} takes the effect cards off every layer before the export: the far object stays its own colour and fails.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneHazeTest {
    /** Levels (0..255) per colour channel the video may differ from the room's picture: codec and colour range. */
    static final double TOL = 14;
    static final double[] OBJ = {200, 60, 60};

    @Test
    public void farThingsTakeTheAirInTheVideoAsTheRoomDrawsThem() throws Exception {
        File out = Emu.dir("scene-haze");
        StringBuilder log = new StringBuilder("scene haze\n");
        Context app = Emu.ins().getTargetContext();
        Emu.turn();

        // the scene: Meadow, haze full, a far and a near object of one colour
        Scene s = Scene.blank("emu-haze", "Emu haze", "meadow");
        s.doc.put("haze", 1.0);
        s.doc.put("wind", 0.0);
        String png = flat(Color.rgb((int) OBJ[0], (int) OBJ[1], (int) OBJ[2]));
        Map<String, String> pictures = new HashMap<>();
        pictures.put("flat", png);
        List<String> ids = new ArrayList<>(Arrays.asList("flat"));
        JSONObject far = s.addPictures("obj", ids, 64, "Far", 0.2);
        JSONObject near = s.addPictures("obj", ids, 64, "Near", 0.8);
        Map<String, Object> at = new HashMap<>();
        at.put("x", 480);
        at.put("y", 690);
        at.put("s", 7.0);
        s.set(far.optString("id"), at, "place far");
        at = new HashMap<>();
        at.put("x", 1440);
        at.put("y", 1004);
        at.put("s", 4.0);
        s.set(near.optString("id"), at, "place near");
        Map<String, int[]> sizes = new HashMap<>();
        sizes.put("flat", new int[]{64, 64});
        SceneMotion.Result baked = SceneMotion.bake(s, sizes, new HashMap<>(), new HashMap<>());
        SceneMotion.Moving mf = baked.layers.get(far.optString("id")), mn = baked.layers.get(near.optString("id"));
        assertNotNull("the far object is baked", mf);
        assertNotNull("the near object is baked", mn);
        log.append(String.format(Locale.ROOT, "far haze %s; near haze %s\n", Arrays.toString(mf.haze), Arrays.toString(mn.haze)));
        assertTrue("the far object has haze in the scene's maths", mf.haze != null && mf.haze[3] > 0.15f);
        assertTrue("the near one has none", mn.haze == null);
        double[][] boxes = {box(mf), box(mn)};
        double[][] patches = {{0.5, 0.12}, {0.5, 0.35}, {0.10, 0.2}, {0.90, 0.2}, {0.5, 0.9}};

        // 1. the same scene through Studio's exporter (first: with no Joy Creator folder chosen the export is a plain file)
        double[][] vid = videoPart(app, s, pictures, boxes, patches, out, log);

        // 2. the room's own picture of the frame
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        String path = SceneStore.save(app, s, new HashMap<>(), null, new HashMap<>(), pictures, null);
        assertNotNull("the scene is in the folder", path);
        double[][] room;
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the room is up", chair);
            SceneRoom r = (SceneRoom) field(a[0], "sceneRoom");
            Emu.ins().runOnMainSync(() -> r.open(path));
            Emu.sleep(3000);
            if (byDesc(root, "The frame is on") == null) {
                Emu.tap(byDesc(root, "Show the frame"));
                Emu.sleep(2000);
            }
            Object rect = null;
            for (int i = 0; i < 20 && rect == null; i++) {
                rect = call(r, "frameRect");
                if (rect == null) Emu.sleep(500);
            }
            assertNotNull("the room shows the frame", rect);
            android.graphics.RectF fr = (android.graphics.RectF) rect;
            SceneStage stage = (SceneStage) field(r, "gl");
            Bitmap[] got = new Bitmap[1];
            for (int i = 0; i < 8 && got[0] == null; i++) {                    // the pictures reach the glass a frame or two after the scene opens
                CountDownLatch l = new CountDownLatch(1);
                Emu.ins().runOnMainSync(() -> stage.grab(Math.round(fr.left), Math.round(fr.top), Math.round(fr.width()), Math.round(fr.height()), b -> {
                    got[0] = b;
                    l.countDown();
                }));
                l.await(5, TimeUnit.SECONDS);
                Emu.sleep(700);
            }
            assertNotNull("the room's picture of the frame", got[0]);
            Emu.save(got[0], new File(out, "1-the-room.png"));
            room = measure(got[0], boxes, patches);
            log.append("room frame ").append(got[0].getWidth()).append('x').append(got[0].getHeight()).append('\n');
            Emu.ins().runOnMainSync(() -> r.close(true));
            Emu.sleep(1500);
        }
        log.append(show("room ", room));
        try {
            // the object colours before any haze, for the near one and as the proof the room's own picture hazes the far one
                double roomShift = Math.abs(room[0][1] - OBJ[1]);
                assertTrue("the room's far object really takes the air (green moved " + roomShift + ")", roomShift > 20);
                for (int c = 0; c < 3; c++) {
                    assertEquals("the near object keeps its own colour in the room, channel " + c, OBJ[c], room[1][c], TOL);
                    assertEquals("the near object keeps its own colour in the video, channel " + c, OBJ[c], vid[1][c], TOL);
                    assertEquals("the far object takes the haze in the video as the room draws it, channel " + c
                            + " (room " + round(room[0][c]) + ", video " + round(vid[0][c]) + ")", room[0][c], vid[0][c], TOL);
                }
                for (int p = 0; p < patches.length; p++)
                    for (int c = 0; c < 3; c++)
                        assertEquals("the backdrop at patch " + p + " is the room's, channel " + c
                                + " (room " + round(room[2 + p][c]) + ", video " + round(vid[2 + p][c]) + ")", room[2 + p][c], vid[2 + p][c], TOL);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(out, "scene-haze.txt"))) {
                o.write(log.toString().getBytes("UTF-8"));
            }
        }
    }

    /** The scene through Studio's own exporter, a frame read from the file: the measures of {@link #measure}. */
    private static double[][] videoPart(Context app, Scene s, Map<String, String> pictures, double[][] boxes, double[][] patches, File out, StringBuilder log) throws Exception {
        File f = StudioScene.stash(app, cc.joycreator.avatar.scene.SceneFile.write(s, new HashMap<>(), new HashMap<>(), pictures).toString());
        Intent it = new Intent(app, FaditorEditorActivity.class).putExtra(RoomExportSheet.EXTRA_DROP_SCENE, f.getAbsolutePath());
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        try {
            FaditorProject proj = null;
            long end = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < end) {
                Emu.sleep(1500);
                Activity a = Emu.resumed();
                if (a == null) continue;
                proj = (FaditorProject) field(a, "project");
                if (proj != null && proj.getTimeline().getSpriteOverlays().size() >= 3) break;
            }
            assertNotNull("the scene arrived in Studio", proj);
            assertTrue("the backdrop and both objects are layers (" + proj.getTimeline().getSpriteOverlays().size() + ")",
                    proj.getTimeline().getSpriteOverlays().size() >= 3);
            Emu.sleep(2000);
            int cards = 0;
            for (SpriteOverlayItem i : proj.getTimeline().getSpriteOverlays()) if (i.getFx() != null) cards += i.getFx().size();
            log.append("effect cards in Studio: ").append(cards).append('\n');
            if ("nohaze".equals(Emu.fault())) for (SpriteOverlayItem i : proj.getTimeline().getSpriteOverlays()) if (i.getFx() != null) i.getFx().copyFrom(new FxStack());
            File video = export(app, proj, log);
            MediaMetadataRetriever mr = new MediaMetadataRetriever();
            try {
                mr.setDataSource(video.getAbsolutePath());
                long dur = Long.parseLong(mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                log.append("video ").append(dur).append(" ms, ").append(video.length()).append(" bytes\n");
                assertTrue("the video has length (" + dur + " ms)", dur >= 1000);
                Bitmap v = mr.getFrameAtTime(Math.min(1000, dur / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                assertNotNull("a frame of the video", v);
                Emu.save(v, new File(out, "2-the-video.png"));
                double[][] vid = measure(v, boxes, patches);
                log.append(show("video", vid));
                return vid;
            } finally {
                mr.release();
            }
        } finally {
            Emu.closeSoon(sc, 15000);
        }
    }

    private static long round(double v) {
        return Math.round(v);
    }

    /** The middle half of a baked layer, as fractions of the frame: {x0, y0, x1, y1}. The pictures here are square. */
    private static double[] box(SceneMotion.Moving m) {
        double hw = m.height * 9 / 16.0 / 2 * 0.5, hh = m.height / 2 * 0.5;
        return new double[]{m.cx - hw, m.cy - hh, m.cx + hw, m.cy + hh};
    }

    /** Mean colour of each object box then each patch (a 6% square about its point), rows of {r, g, b}. */
    private static double[][] measure(Bitmap b, double[][] boxes, double[][] patches) {
        List<double[]> out = new ArrayList<>();
        for (double[] q : boxes) out.add(mean(b, q[0], q[1], q[2], q[3]));
        for (double[] p : patches) out.add(mean(b, p[0] - 0.03, p[1] - 0.03 * 16 / 9, p[0] + 0.03, p[1] + 0.03 * 16 / 9));
        return out.toArray(new double[0][]);
    }

    private static double[] mean(Bitmap b, double x0, double y0, double x1, double y1) {
        int w = b.getWidth(), h = b.getHeight();
        int a = Math.max(0, (int) (x0 * w)), c = Math.min(w, (int) (x1 * w)), d = Math.max(0, (int) (y0 * h)), e = Math.min(h, (int) (y1 * h));
        double r = 0, g = 0, bl = 0;
        int n = 0;
        for (int y = d; y < e; y++)
            for (int x = a; x < c; x++) {
                int v = b.getPixel(x, y);
                r += Color.red(v);
                g += Color.green(v);
                bl += Color.blue(v);
                n++;
            }
        return n == 0 ? new double[]{-999, -999, -999} : new double[]{r / n, g / n, bl / n};
    }

    private static String show(String who, double[][] m) {
        StringBuilder sb = new StringBuilder();
        String[] names = {"far object ", "near object", "patch 0", "patch 1", "patch 2", "patch 3", "patch 4"};
        for (int i = 0; i < m.length; i++)
            sb.append(String.format(Locale.ROOT, "%s %s: %.0f %.0f %.0f\n", who, names[i], m[i][0], m[i][1], m[i][2]));
        return sb.toString();
    }

    private static String flat(int colour) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    private static File export(Context app, FaditorProject p, StringBuilder log) throws Exception {
        HandlerThread thread = new HandlerThread("scene-haze-export");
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
        if (!v.isFile() && q.startsWith("content://")) {
            v = new File(app.getCacheDir(), "scene-haze.mp4");
            try (java.io.InputStream in = app.getContentResolver().openInputStream(android.net.Uri.parse(q));
                 java.io.FileOutputStream o = new java.io.FileOutputStream(v)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
        }
        return v;
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    private static Object call(Object o, String name) throws Exception {
        java.lang.reflect.Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = m.invoke(o);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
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
