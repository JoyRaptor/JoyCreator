package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.RoomExportSheet;

/**
 * AVA-m (12-17): one versioned rig (Topps, format joycreator.character/N) through Studio on a device: dropped in as a character
 * item, drawn in the preview, saved, the project opened again from its file (the item keeps its file, its id and its take, and
 * draws again), then the reopened project through Studio's own exporter (a frame of the video holds him).
 *
 * <p>Safe on a phone with real work: the project is named "TEST AVA-m round trip"; at the end the video is deleted (or put in the
 * folder's Trash) and the project put in the folder's Trash. Pictures: files/avatar-emu/round-trip/*.png.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarStudioRoundTripTest {
    static final String NAME = "TEST AVA-m round trip";
    private final StringBuilder log = new StringBuilder();
    private int fails;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void aRigGoesThroughStudioAndBack() throws Exception {
        File out = Emu.dir("round-trip");
        Context c = Emu.ins().getTargetContext();
        final boolean translated = !"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0]);
        if (translated) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;   // (AVA-y, the emulator only)
        try {
            AvatarSendToStudioTest.chooseFolder(c, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        String projectId = null, videoAt = null;
        boolean finished = false;
        try {
            // ── 1. in: the rig dropped into a new Studio project ──
            Intent drop = new Intent(c, FaditorEditorActivity.class)
                    .putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, CharacterLoader.assetRef(CharacterAssets.TOPPS))
                    .putExtra(RoomExportSheet.EXTRA_DROP_KEY_COLOUR, 0)
                    .putExtra(RoomExportSheet.EXTRA_OPEN_EXPORT, false);
            String ref, uid, take;
            ActivityScenario<FaditorEditorActivity> sc1 = ActivityScenario.launch(drop);
            try {
                SpriteOverlayItem item = waitForCharacter(60_000);
                check(item != null, "Studio opened a new project with Topps in it");
                if (item == null) return;
                FaditorEditorActivity a = (FaditorEditorActivity) Emu.resumed();
                FaditorProject p = (FaditorProject) field(a, "project");
                projectId = p.getId();
                Emu.ins().runOnMainSync(() -> p.setName(NAME));
                ref = item.getCharacterRef();
                uid = item.getCharacterUid();
                take = item.getCharacterTake();
                CharacterLoader.Loaded l = CharacterLoader.load(c, ref);
                String format = l == null ? null : l.doc.json.optString("format");
                log.append("(item ").append(ref).append(", uid ").append(uid).append(", take ").append(take == null ? 0 : take.length()).append(" chars)\n");
                check(format != null && format.matches("joycreator\\.character/\\d+"), "the item's character is the versioned format (" + format + ")");
                Emu.sleep(1500);
                double drawn = drawnShare(a, item, out, "1-preview-new");
                check(drawn > 0.01, "the preview draws him (" + pct(drawn) + " of the layer)");
                // ── 2. saved ──
                Emu.ins().runOnMainSync(() -> {
                    try {
                        Method m = FaditorEditorActivity.class.getDeclaredMethod("saveProjectNow");
                        m.setAccessible(true);
                        m.invoke(a);
                    } catch (Exception e) {
                        throw new AssertionError("FaditorEditorActivity.saveProjectNow() is gone; update this test", e);
                    }
                });
                Emu.sleep(2500);
                FaditorProject onDisk = loadOffMain(c, projectId);
                check(onDisk != null && hasCharacter(onDisk, ref, uid), "the saved file holds the character item (file and id)");
            } finally {
                Emu.closeSoon(sc1, 15000);                                      // (close() once hung 25 minutes: never waited on)
            }
            Emu.sleep(2500);

            // ── 3. opened again from its file ──
            Intent reopen = new Intent(c, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId);
            ActivityScenario<FaditorEditorActivity> sc2 = ActivityScenario.launch(reopen);
            try {
                SpriteOverlayItem item = waitForCharacter(60_000);
                check(item != null, "opened again, the project still has Topps");
                if (item == null) return;
                check(ref.equals(item.getCharacterRef()) && String.valueOf(uid).equals(String.valueOf(item.getCharacterUid())),
                        "...the same character file and id");
                check(String.valueOf(take).equals(String.valueOf(item.getCharacterTake())), "...the same take");
                FaditorEditorActivity a = (FaditorEditorActivity) Emu.resumed();
                FaditorProject p = (FaditorProject) field(a, "project");
                check(NAME.equals(p.getName()), "...under its TEST name (" + p.getName() + ")");
                Emu.sleep(1500);
                double drawn = drawnShare(a, item, out, "2-preview-reopened");
                check(drawn > 0.01, "...and the preview draws him again (" + pct(drawn) + " of the layer)");

                // ── 4. out: the reopened project through Studio's own exporter ──
                AtomicReference<String> at = new AtomicReference<>();
                File video = AvatarKeyVideoTest.export(c, p, at);
                videoAt = at.get();
                check(video.isFile() && video.length() > 1000, "the video file was written (" + video.length() + " bytes)");
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(video.getAbsolutePath());
                    long dur = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    check(dur >= 500, "the video has length (" + dur + " ms)");
                    Bitmap f = r.getFrameAtTime(Math.min(1000, dur / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                    check(f != null, "a frame comes out of the video");
                    if (f != null) {
                        Emu.save(f, new File(out, "3-video-frame.png"));
                        int lit = 0, n = 0;
                        for (int y = f.getHeight() / 4; y < f.getHeight() * 3 / 4; y += 4)
                            for (int x = f.getWidth() / 4; x < f.getWidth() * 3 / 4; x += 4) {
                                n++;
                                int px = f.getPixel(x, y);
                                if (((px >> 16) & 255) + ((px >> 8) & 255) + (px & 255) > 90) lit++;   // not the black under him
                            }
                        check(lit > n / 20, "Topps is in the video's middle (" + lit + " of " + n + " samples not black)");
                        f.recycle();
                    }
                } finally {
                    r.release();
                }
                finished = true;
            } finally {
                Emu.closeSoon(sc2, 15000);
            }
        } finally {
            Emu.sleep(2000);
            cleanUp(c, projectId, videoAt);
            if (!finished) check(false, "the test ran to its end");
            Log.i(Emu.TAG, "studio round trip:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "round-trip.txt"))) {
                w.write(log.toString());
            }
            org.junit.Assert.assertEquals("studio round trip (see the AvatarEmu log):\n" + log, 0, fails);
        }
    }

    private static String pct(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", v * 100);
    }

    private static boolean hasCharacter(FaditorProject p, String ref, String uid) {
        for (SpriteOverlayItem i : p.getTimeline().getSpriteOverlays())
            if (i.isCharacter() && String.valueOf(ref).equals(i.getCharacterRef()) && String.valueOf(uid).equals(String.valueOf(i.getCharacterUid()))) return true;
        return false;
    }

    private static FaditorProject loadOffMain(Context c, String id) throws InterruptedException {
        FaditorProject[] got = {null};
        Thread t = new Thread(() -> got[0] = new ProjectStorage(c).load(id));
        t.start();
        t.join(30000);
        return got[0];
    }

    /** Studio's preview layer at the item's start (as a scrub there draws it); the share of it that is drawn. */
    private static double drawnShare(Activity a, SpriteOverlayItem item, File out, String name) throws Exception {
        SpriteOverlayView v = null;                                             // (the layer that holds this item: there are several)
        for (SpriteOverlayView sv : find(a.getWindow().getDecorView(), SpriteOverlayView.class))
            for (SpriteOverlayItem i : AvatarX6PopupTest.items(sv)) if (i == item || i.getId().equals(item.getId())) v = sv;
        if (v == null) return 0;
        final SpriteOverlayView fv = v;
        Bitmap[] b = new Bitmap[1];
        double share = 0;
        for (int tries = 0; tries < 10 && share <= 0.01; tries++) {             // (the character's picture may come on its own thread)
            final long t = item.getStartMs() + 33 + tries * 33L;
            Emu.ins().runOnMainSync(() -> {
                fv.setPlayheadMs(t);
                b[0] = Bitmap.createBitmap(Math.max(1, fv.getWidth()), Math.max(1, fv.getHeight()), Bitmap.Config.ARGB_8888);
                fv.draw(new android.graphics.Canvas(b[0]));
            });
            share = AvatarStudioDrawTest.share(b[0], null, 0);
            if (share <= 0.01) Emu.sleep(500);
        }
        Emu.save(b[0], new File(out, name + "-layer.png"));
        AvatarSendToStudioTest.shot(out, name, null);
        return share;
    }

    private void cleanUp(Context c, String projectId, String videoAt) {
        if (videoAt != null) {
            boolean gone;
            try {
                if (videoAt.startsWith("content://")) gone = android.provider.DocumentsContract.deleteDocument(c.getContentResolver(), Uri.parse(videoAt));
                else if (Emu.folderPathOf(c, videoAt) != null) gone = Emu.trashExported(c, videoAt);
                else gone = new File(videoAt.startsWith("file://") ? Uri.parse(videoAt).getPath() : videoAt).delete();
            } catch (Exception e) {
                gone = false;
                log.append("video delete: ").append(e).append('\n');
            }
            check(gone, "the TEST video is deleted (or in the folder's Trash)");
        }
        new File(c.getCacheDir(), "key-video.mp4").delete();
        if (projectId == null) return;
        final String id = projectId;
        boolean[] gone = {false};
        Thread t = new Thread(() -> gone[0] = new ProjectStorage(c).delete(id));
        t.start();
        try {
            t.join(60000);
        } catch (InterruptedException ignored) {
        }
        check(gone[0], "the TEST project is put in the folder's Trash");
    }

    private static SpriteOverlayItem waitForCharacter(long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            Emu.sleep(1000);
            Activity a = Emu.resumed();
            if (!(a instanceof FaditorEditorActivity)) continue;
            FaditorProject p = (FaditorProject) field(a, "project");
            if (p == null) continue;
            for (SpriteOverlayItem i : p.getTimeline().getSpriteOverlays()) if (i.isCharacter()) return i;
        }
        return null;
    }

    private static <T extends View> List<T> find(View root, Class<T> type) {
        List<T> hits = new ArrayList<>();
        Emu.ins().runOnMainSync(() -> walk(root, type, hits));
        return hits;
    }

    private static <T extends View> void walk(View v, Class<T> type, List<T> hits) {
        if (type.isInstance(v)) hits.add(type.cast(v));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), type, hits);
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
