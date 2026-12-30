package com.fadcam.ui.faditor.oldfilm;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.media.OldTakeTimes;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AUD-old, in the real editor: a screen recording from before 2026-12-24 brought into a new film is noticed, offered to be put
 * right with one button, put right in a copy, and given back by one Undo. The film in the assets is 90 small pictures written
 * by the film writer as it was then, up to 1.4 s out of place. On a real phone only: the editor rewrites such a film with our
 * FFmpeg before it plays it, and that is ARM code, which kills the app on the cloud emulator.
 */
@RunWith(AndroidJUnit4.class)
public final class OldRecordingTest {
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Context app = ins.getTargetContext();
    private File film;
    private FaditorEditorActivity editor;

    @Before public void ready() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: our FFmpeg does not run here", android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        for (String old : new String[]{"oldfilm_1_offer", "oldfilm_2_fixed"}) new File(app.getFilesDir(), "avatar-emu/oldfilm/" + old + ".png").delete();
        film = new File(app.getFilesDir(), "TEST-old-recording.mp4");
        try (InputStream in = ins.getContext().getAssets().open("oldfilm/still_screen_before_1224.mp4"); FileOutputStream out = new FileOutputStream(film)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        android.accessibilityservice.AccessibilityServiceInfo i = ins.getUiAutomation().getServiceInfo();
        i.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ins.getUiAutomation().setServiceInfo(i);
    }

    @After public void back() {
        if (editor != null) {
            FaditorProject p = project();
            ins.runOnMainSync(editor::finish);
            SystemClock.sleep(2500);
            if (p != null) new ProjectStorage(app).delete(p.getId());
        }
        if (film != null) film.delete();
    }

    @Test public void offeredFixedAndTakenBack() throws Exception {
        byte[] before = Files.readAllBytes(film.toPath());
        OldTakeTimes.Found f = OldTakeTimes.look(film);
        assertNotNull("the film in the assets is not an old one", f);
        assertTrue("worst " + f.worstMs, f.worstMs > 1000);
        open(film);
        AccessibilityNodeInfo fix = find(app.getString(R.string.old_rec_fix), 40_000);
        assertNotNull("nothing is offered", fix);
        SystemClock.sleep(700);     // it has faded in
        shot("TEST_oldfilm_1_offer");
        assertEquals("nothing happens without a tap", Uri.fromFile(film).toString(), source().toString());
        assertTrue(fix.performAction(AccessibilityNodeInfo.ACTION_CLICK) || fix.getParent().performAction(AccessibilityNodeInfo.ACTION_CLICK));
        long until = SystemClock.elapsedRealtime() + 20_000;
        while (source().equals(Uri.fromFile(film)) && SystemClock.elapsedRealtime() < until) SystemClock.sleep(200);
        Uri now = source();
        assertNotEquals("the clip still plays the old film", Uri.fromFile(film), now);
        SystemClock.sleep(1200);
        shot("TEST_oldfilm_2_fixed");
        File copy = new File(now.getPath());
        assertTrue("the copy belongs to the project: " + copy, copy.getPath().contains(project().getId()));
        assertNull("and has nothing left to put right", OldTakeTimes.look(copy));
        assertArrayEquals("the recording is untouched", before, Files.readAllBytes(film.toPath()));
        assertEquals("one clip as before", 1, count());
        ins.runOnMainSync(() -> editor.findViewById(R.id.btn_undo).performClick());
        SystemClock.sleep(2500);
        assertEquals("one Undo gives the recording back", Uri.fromFile(film), source());
        assertEquals(1, count());
    }

    /** A film from today's recorders, or anybody else's, is left in peace. */
    @Test public void aGoodFilmIsLeftInPeace() throws Exception {
        assertTrue(OldTakeTimes.repair(film));
        open(film);
        assertNull("it was called old", find(app.getString(R.string.old_rec_fix), 12_000));
        assertEquals(Uri.fromFile(film), source());
    }

    private void open(File f) {
        Instrumentation.ActivityMonitor m = ins.addMonitor(FaditorEditorActivity.class.getName(), null, false);
        app.startActivity(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_VIDEO_URI, Uri.fromFile(f).toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        editor = (FaditorEditorActivity) m.waitForActivityWithTimeout(40_000);
        assertNotNull("the editor did not open", editor);
        long until = SystemClock.elapsedRealtime() + 40_000;
        while (count() < 1 && SystemClock.elapsedRealtime() < until) SystemClock.sleep(200);
        assertEquals("the film is not in it", 1, count());
    }

    private FaditorProject project() {
        AtomicReference<FaditorProject> p = new AtomicReference<>();
        ins.runOnMainSync(() -> {
            try {
                java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("project");
                f.setAccessible(true);
                p.set((FaditorProject) f.get(editor));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        return p.get();
    }

    private int count() {
        FaditorProject p = project();
        int n = 0;
        if (p != null) for (int i = 0; i < p.getTimeline().getClipCount(); i++) if (!p.getTimeline().getClip(i).isImageClip()) n++;
        return n;
    }

    private Uri source() {
        Clip c = project().getTimeline().getClip(0);
        return c.getSourceUri();
    }

    private AccessibilityNodeInfo find(String words, long ms) {
        UiAutomation ui = ins.getUiAutomation();
        for (long until = SystemClock.elapsedRealtime() + ms; SystemClock.elapsedRealtime() < until; SystemClock.sleep(150)) {
            for (AccessibilityWindowInfo w : ui.getWindows()) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) if (n.isVisibleToUser()) return n;
            }
        }
        return null;
    }

    private void shot(String name) {
        try {
            File dir = new File(app.getFilesDir(), "avatar-emu/oldfilm");
            dir.mkdirs();
            Bitmap b = ins.getUiAutomation().takeScreenshot();
            try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        } catch (Exception e) { Log.w("OldRecordingTest", "no picture " + name, e); }
    }
}
