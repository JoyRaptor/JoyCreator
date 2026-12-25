package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.motion.emu.SlideViewSurvivesTest;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;

import java.io.File;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The pieces of the tests of a film with a card that can't be drawn: {@link SlideFilmAskTest}, {@link SlideFilmLeftOutTest}. */
public abstract class SlideFilmAsk {

    /** A run stops a whole class after fifteen minutes; an export is waited for until shortly before, so that it says why. */
    private static final long BORN = android.os.SystemClock.uptimeMillis(), MOST = 14 * 60_000;

    final Context app = Emu.ins().getTargetContext();
    final File out = Emu.dir("slide-ask");
    Activity editor;

    /** What an export came to: a film, or why not, and what it said it left out. */
    final class Ears implements ExportSheetParts.Events {
        final CountDownLatch done = new CountDownLatch(1);
        volatile String film, why, notes;
        final BroadcastReceiver receiver = ExportSheetParts.receiver(this);
        Ears() { Emu.ins().runOnMainSync(() -> ExportSheetParts.listen(app, receiver)); }
        @Override public void onStarted() { }
        @Override public void onProgress(float v, int item, int items, long bytes, long etaMs, @Nullable String phase) { }
        @Override public void onFinalizing() { }
        @Override public void onCompletedNotes(@NonNull String n) { notes = n; }
        @Override public void onCompleted(@Nullable String o, boolean audioOnly, boolean copyToFolderFailed) { film = o; done.countDown(); }
        @Override public void onError(@Nullable String m, @Nullable String c) { why = m + " (" + c + ")"; done.countDown(); }
        @Override public void onCancelled() { why = "cancelled"; done.countDown(); }
        void await() throws Exception {
            try {
                assertTrue("the export ends", done.await(MOST - (android.os.SystemClock.uptimeMillis() - BORN), TimeUnit.MILLISECONDS));
            } finally {
                app.unregisterReceiver(receiver);
            }
            Log.i(Emu.TAG, "export: film " + film + ", why not " + why + ", notes " + notes);
        }
    }

    Clip film(int frames) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_ask" + frames + ".mp4");
        MotionFootageTransitionTest.film(f, 640, 360, frames);
        long ms = frames * 1000L / 30;
        Clip c = new Clip(Uri.fromFile(f), ms);
        c.setOutPointMs(ms);
        return c;
    }

    FaditorProject project(String name) {
        FaditorProject p = new FaditorProject(name);
        p.setCanvasPreset("9_16");
        p.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
        return p;
    }

    /** A full-screen card of two seconds whose film was never drawn; its page is gone too, so it can't be. */
    Clip fullScreen(File dir) {
        File never = new File(dir, "slides/never.mp4");
        Clip c = new Clip(Uri.fromFile(never), 2000);
        c.setOutPointMs(2000);
        c.setGeneratedSource(new GeneratedSource(GeneratedSource.MODE_FULLSCREEN, Uri.fromFile(new File(dir, "slides/never.html")).toString(), "never", 2000, 540, 960));
        return c;
    }

    void open(FaditorProject p) throws Exception {
        assertTrue(new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.resumed(FaditorEditorActivity.class, 120_000);
        editor = SlideViewSurvivesTest.editorInFront();
    }

    @After public void close() {
        if (editor != null) Emu.ins().runOnMainSync(editor::finish);
        Emu.sleep(1500);
    }

    void export() {
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("startOutOfProcessExport", boolean.class);
                m.setAccessible(true);
                m.invoke(editor, false);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not start an export", e);
            }
        });
    }

    void shows(String name) throws Exception { Emu.save(Emu.screen(), new File(out, name + ".png")); }

    static int drawn(@Nullable File dir) {
        String[] f = dir == null ? null : dir.list((d, n) -> n.matches("frame\\d+\\.png"));
        return f == null ? 0 : f.length;
    }

    /** The folder of a card's pictures; its last part of the name follows the card, so it is found by its page's hash. */
    static File frames(File dir, String hash) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) {
            if (f.isDirectory() && f.getName().contains(hash)) return f;
            File in = f.isDirectory() ? frames(f, hash) : null;
            if (in != null) return in;
        }
        return null;
    }

    /** When the card's first picture was written; 0 while there is none. */
    static long firstAt(File dir, String hash) {
        File f = frames(dir, hash);
        return f == null ? 0 : new File(f, "frame0000.png").lastModified();
    }

    void crashWhileDrawing(File dir, String hash) throws Exception {
        boolean begun = false;
        for (int i = 0; i < 2400 && !begun; i++) {
            File f = frames(dir, hash);
            int n = f == null ? 0 : drawn(f);
            begun = n >= 3 && n < 120;
            if (!begun) Emu.sleep(50);
        }
        assertTrue("the card is being drawn", begun);
        long at = firstAt(dir, hash);
        SlideViewSurvivesTest.crash(app, "chrome://crash");
        for (int i = 0; i < 1200 && firstAt(dir, hash) == at; i++) Emu.sleep(50);   // the half card is thrown away
    }

    /** Pictures of the film at these moments, and how many of their points are the card's green. */
    int[] look(String film, String name, long... ms) throws Exception {
        Emu.sleep(2500);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        int[] green = new int[ms.length];
        try {
            r.setDataSource(Emu.exportedFile(app, film, name + ".mp4").getAbsolutePath());
            Log.i(Emu.TAG, name + " lasts " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms");
            for (int i = 0; i < ms.length; i++) {
                Bitmap b = r.getFrameAtTime(ms[i] * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) {
                    Log.i(Emu.TAG, name + " has no picture at " + ms[i]);
                    continue;
                }
                Emu.save(b, new File(out, name + "-" + ms[i] + ".png"));
                green[i] = SlideViewSurvivesTest.count(b.copy(Bitmap.Config.ARGB_8888, false), SlideViewSurvivesTest.GREEN);
            }
            return green;
        } finally {
            r.release();
            Emu.trashExported(app, film);
        }
    }
}
