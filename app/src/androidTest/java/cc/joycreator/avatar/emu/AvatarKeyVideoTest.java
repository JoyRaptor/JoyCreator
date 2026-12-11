package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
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
import com.fadcam.ui.faditor.model.SolidColour;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.studio.RoomExportSheet;

/**
 * AVA-h, video with a key colour, on a real phone: what the room's export sheet does for Video with Key green (its own extras, as
 * {@code RoomExportSheet.toStudio} sends them): Studio opens a new project with built-in Topps over a key-green colour clip and its
 * export sheet up; then the project goes through Studio's own exporter. The video's corners must be key green (what a video editor
 * keys out) and Topps must be in the middle, not green.
 *
 * <p>Safe on a phone with real work: the project is renamed "TEST AVA-h key video"; at the end the video file is deleted and the
 * project put in the folder's Trash. Pictures: files/avatar-emu/key-video/*.png.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarKeyVideoTest {
    static final String NAME = "TEST AVA-h key video";
    private final StringBuilder log = new StringBuilder();
    private int fails;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void videoWithAKeyColour() throws Exception {
        // a device only: Studio's sound tools (ffmpeg-kit) are ARM-only, and an x86 emulator's ARM translation dies on them
        // (SIGILL, every time, a retry too) as soon as Studio opens. SKIPPED, said as such, never counted as a pass; its proof
        // is a device run, and emulator video export coverage is POINTS row AVA-y.
        String abi = android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "";
        if (!abi.startsWith("arm")) {
            String why = "SKIPPED: ARM-only ffmpeg on x86 emulator (" + abi + ")";
            Log.i(Emu.TAG, why);
            org.junit.Assume.assumeTrue(why, false);
        }
        File out = Emu.dir("key-video");
        Context c = Emu.ins().getTargetContext();
        // AVA-y: the cloud emulator is an x86 image running the app's ARM libraries through a translator that dies (SIGILL) on one
        // instruction of ffmpeg's ebur128 loudness code, which the export sheet runs for its readout; that readout is not what this
        // test is about, so it is off there. On a real (ARM) phone nothing changes.
        final boolean translated = !"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0]);
        if (translated) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
        try {
            AvatarSendToStudioTest.chooseFolder(c, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        Intent it = new Intent(c, FaditorEditorActivity.class)
                .putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, CharacterLoader.assetRef(CharacterAssets.TOPPS))
                .putExtra(RoomExportSheet.EXTRA_DROP_KEY_COLOUR, SolidColour.KEY_GREEN)
                .putExtra(RoomExportSheet.EXTRA_OPEN_EXPORT, true);
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        String projectId = null, videoAt = null;
        boolean finished = false;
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
            check(item != null, "Studio opened a project with Topps in it");
            if (item == null) return;
            projectId = proj.getId();
            final FaditorProject p = proj;
            Emu.ins().runOnMainSync(() -> p.setName(NAME));
            Emu.sleep(2500);
            shot(out, "1-studio-export-sheet");                                 // Video asks for the export sheet: it is up
            check(p.getTimeline().getClipCount() == 1, "under him: one colour clip (" + p.getTimeline().getClipCount() + " clip)");
            Emu.shell("input keyevent 4");                                       // the sheet down; the export below is Studio's own exporter
            Emu.sleep(1500);
            shot(out, "2-studio-green-under-topps");

            AtomicReference<String> at = new AtomicReference<>();
            File video = export(c, p, at);
            videoAt = at.get();
            check(video.isFile() && video.length() > 1000, "the video file was written (" + video.length() + " bytes)");
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(video.getAbsolutePath());
                long dur = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                check(dur >= 500, "the video has length (" + dur + " ms)");
                Bitmap f = r.getFrameAtTime(Math.min(1000, dur / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                check(f != null, "a frame comes out of the video");
                if (f == null) return;
                Emu.save(f, new File(out, "3-video-frame.png"));
                int w = f.getWidth(), h = f.getHeight();
                int[][] corners = {{w / 20, h / 20}, {w - 1 - w / 20, h / 20}, {w / 20, h - 1 - h / 20}, {w - 1 - w / 20, h - 1 - h / 20}};
                int green = 0;
                StringBuilder cs = new StringBuilder();
                for (int[] q : corners) {
                    int px = f.getPixel(q[0], q[1]);
                    cs.append(String.format(Locale.ROOT, " #%06X", px & 0xFFFFFF));
                    if (near(px, SolidColour.KEY_GREEN, 40)) green++;
                }
                check(green == 4, "the video's corners are key green #00B140 (" + cs.toString().trim() + ")");
                int notGreen = 0, n = 0;
                for (int y = h / 4; y < h * 3 / 4; y += 4)
                    for (int x = w / 4; x < w * 3 / 4; x += 4) {
                        n++;
                        if (!near(f.getPixel(x, y), SolidColour.KEY_GREEN, 60)) notGreen++;
                    }
                check(notGreen > n / 20, "Topps is in the middle, not green (" + notGreen + " of " + n + " samples)");
                f.recycle();
            } finally {
                r.release();
            }
            finished = true;
        } finally {
            Emu.closeSoon(sc, 15000);
            Emu.sleep(2000);
            cleanUp(c, projectId, videoAt);
            if (!finished) check(false, "the test ran to its end");
            Log.i(Emu.TAG, "key video:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "key-video.txt"))) {
                w.write(log.toString());
            }
            org.junit.Assert.assertEquals("key video (see the AvatarEmu log):\n" + log, 0, fails);
        }
    }

    private static boolean near(int px, int want, int tol) {
        return Math.abs(((px >> 16) & 255) - ((want >> 16) & 255)) <= tol
                && Math.abs(((px >> 8) & 255) - ((want >> 8) & 255)) <= tol
                && Math.abs((px & 255) - (want & 255)) <= tol;
    }

    /** The video deleted, the TEST project into the folder's Trash (off the main thread, as Studio's own delete runs). */
    private void cleanUp(Context c, String projectId, String videoAt) {
        if (videoAt != null) {
            boolean gone;
            try {
                if (videoAt.startsWith("content://")) gone = android.provider.DocumentsContract.deleteDocument(c.getContentResolver(), Uri.parse(videoAt));
                else if (Emu.folderPathOf(c, videoAt) != null) gone = Emu.trashExported(c, videoAt);      // into the folder's Trash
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

    /** The whole project through Studio's own exporter, on a thread with a looper (as the export service runs it). */
    private static File export(Context app, FaditorProject p, AtomicReference<String> path) throws Exception {
        HandlerThread thread = new HandlerThread("key-video-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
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
            if (!done.await(500, TimeUnit.SECONDS)) throw new AssertionError("the export did not finish in time");
        } finally {
            thread.quitSafely();
        }
        if (error.get() != null) throw error.get();
        if (path.get() == null) throw new AssertionError("the export named no file");
        return Emu.exportedFile(app, path.get(), "key-video.mp4");
    }

    private static void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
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
