package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STU-bendmain: Bend on a clip of the main track, by hand. A film and a still that is shrunk and turned are each
 * selected, the box's Bend button is pressed and a dot of the net is dragged with a finger. One drag is one Undo, the
 * bend is saved with the film, the film shows it, and the paused preview shows what the film shows.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioBendMainTest {
    private static final long[] TIMES = {1000, 3000};
    private static final String[] NAMES = {"film", "placed still"};

    private final Context app = MotionEmu.ins().getTargetContext();
    private FaditorEditorActivity a;
    private FaditorProject p;
    private int shots;
    private final List<String> wrong = new ArrayList<>();

    @Test public void bendOnMainClips() throws Exception {
        project();
        Bitmap[] seen = new Bitmap[TIMES.length];
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(5000);

            for (int i = 0; i < TIMES.length; i++) {
                final int which = i;
                String name = NAMES[i];
                onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, TIMES[which]));
                Thread.sleep(900);
                // The user's own tap on the clip in the timeline: what the timeline tells the editor then.
                onMain(() -> {
                    Object taps = field(field(a, "editorTimeline"), "listener");
                    ((com.fadcam.ui.faditor.timeline.EditorTimelineView.OnSegmentActionListener) taps).onSegmentSelected(which);
                });
                Thread.sleep(1500);
                shot(name + "-selected");
                boolean button = pill(BEND) != null;
                check(name + ": its box has a Bend button", button, "none");
                if (!button) continue;
                int steps = undos();
                tap(pill(BEND));
                Thread.sleep(900);
                shot(name + "-net");
                check(name + ": Bend shows the net", net(), "no net");
                if (!net()) continue;

                // The middle dot, pulled down and to the right.
                drag(4, 34, 26);
                Thread.sleep(1200);
                shot(name + "-bent");
                check(name + ": a dragged dot bends the clip", clip(which).hasMesh(), "no bend");
                check(name + ": one drag is one Undo step", undos() == steps + 1, (undos() - steps) + " steps");
                if (!clip(which).hasMesh()) continue;
                float[] first = clip(which).getMesh().handles().clone();

                // A second drag, then Undo: back to the first bend, not to none.
                drag(4, -20, 22);
                Thread.sleep(1200);
                check(name + ": a second drag is a second step", undos() == steps + 2, (undos() - steps) + " steps");
                onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
                Thread.sleep(1200);
                shot(name + "-undone-once");
                check(name + ": Undo takes back one drag only", clip(which).hasMesh() && same(first, clip(which).getMesh().handles()),
                        clip(which).hasMesh() ? "another bend" : "no bend left");
            }

            // The preview, with the box put away.
            if (pill(DONE) != null) tap(pill(DONE));
            Thread.sleep(800);
            for (int i = 0; i < TIMES.length; i++) {
                final long ms = TIMES[i];
                onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
                Thread.sleep(3500);
                seen[i] = MotionOrderParityTest.halved(StudioEveryEffectTest.onScreen(a));
                shot(NAMES[i] + "-preview");
            }
        }

        // The film of what was saved, and the same film with the bends taken out.
        FaditorProject saved = new ProjectStorage(app).load(p.getId());
        assertTrue("the project is read back", saved != null);
        List<Clip> clips = saved.getTimeline().getClips();
        for (int i = 0; i < TIMES.length; i++) check(NAMES[i] + ": the bend is saved with the film", clips.get(i).hasMesh(), "not saved");
        Bitmap[] film = frames(saved);
        for (Clip c : clips) c.setMesh(null);
        Bitmap[] flat = frames(saved);
        Bitmap sheet = Bitmap.createBitmap(TIMES.length * film[0].getWidth(), 3 * film[0].getHeight(), Bitmap.Config.ARGB_8888);
        sheet.setDensity(Bitmap.DENSITY_NONE);
        Canvas c = new Canvas(sheet);
        for (int i = 0; i < TIMES.length; i++) {
            Bitmap[] rows = {flat[i], film[i], seen[i]};
            for (int r = 0; r < 3; r++) if (rows[r] != null) c.drawBitmap(rows[r], i * film[0].getWidth(), r * film[0].getHeight(), null);
            double shows = StudioEveryEffectTest.off(film[i], flat[i]);
            check(NAMES[i] + ": the film shows the bend", shows > 1.0, "film differs from the unbent film by " + two(shows));
            if (seen[i] == null) { check(NAMES[i] + ": the preview was looked at", false, "no picture"); continue; }
            double apart = MotionFootageTransitionTest.differs(StudioEveryEffectTest.quarter(seen[i]), StudioEveryEffectTest.quarter(film[i]));
            double off = StudioEveryEffectTest.off(seen[i], film[i]);
            MotionEmu.log("BENDMAIN " + NAMES[i] + ": preview and film apart " + two(apart * 100) + "%, off " + two(off)
                    + "; the bend changes the film by " + two(shows));
            check(NAMES[i] + ": the preview shows what the film shows", apart <= 0.02 && off <= 5, "apart " + two(apart * 100) + "%, off " + two(off));
        }
        // Rows: the film unbent, the film, the preview.
        MotionEmu.save(sheet, new File(MotionEmu.dir(p.getName()), "sheet.png"));
        MotionEmu.log("BENDMAIN " + (wrong.isEmpty() ? "PASS" : "FAIL " + wrong));
        assertTrue("Bend on main clips: " + wrong, wrong.isEmpty());
    }

    private static double two(double v) { return Math.round(v * 100) / 100.0; }

    private Clip clip(int i) { return timeline(a).getClips().get(i); }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private View box() { return (View) field(a, "transformOverlay"); }

    private static final int DONE = 1, BEND = 2;   // TransformPillsAccess

    /** Where a pill of the box is on the screen (its middle), or null while the box does not show it. */
    private float[] pill(int id) throws Exception {
        View v = box();
        if (!(v instanceof com.fadcam.ui.faditor.transform.TransformOverlayView) || v.getVisibility() != View.VISIBLE) return null;
        float[][] out = {null};
        onMain(() -> {
            try {
                Class<?> c = com.fadcam.ui.faditor.transform.TransformOverlayView.class;
                java.lang.reflect.Method shown = c.getDeclaredMethod("a11yShown", int.class);
                java.lang.reflect.Method rect = c.getDeclaredMethod("a11yRect", int.class, android.graphics.RectF.class);
                shown.setAccessible(true);
                rect.setAccessible(true);
                if (!(Boolean) shown.invoke(v, id)) return;
                android.graphics.RectF r = new android.graphics.RectF();
                rect.invoke(v, id, r);
                int[] at = new int[2];
                v.getLocationOnScreen(at);
                out[0] = new float[]{at[0] + r.centerX(), at[1] + r.centerY()};
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        return out[0];
    }

    /** A finger's tap. */
    private static void tap(float[] at) throws Exception {
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, at[0], at[1]);
        Thread.sleep(60);
        put(down, MotionEvent.ACTION_UP, at[0], at[1]);
        Thread.sleep(400);
    }

    private boolean net() {
        View v = box();
        return v instanceof com.fadcam.ui.faditor.transform.TransformOverlayView
                && ((com.fadcam.ui.faditor.transform.TransformOverlayView) v).isBendVisible();
    }

    private static boolean same(float[] x, float[] y) {
        if (x.length != y.length) return false;
        for (int i = 0; i < x.length; i++) if (Math.abs(x[i] - y[i]) > 1e-4f) return false;
        return true;
    }

    /** A finger on dot {@code dot} of the net, dragged by so many dp. */
    private void drag(int dot, float dxDp, float dyDp) throws Exception {
        View v = box();
        float[] dots;
        try {
            Field f = com.fadcam.ui.faditor.transform.TransformOverlayView.class.getDeclaredField("bendDots");
            f.setAccessible(true);
            dots = ((float[]) f.get(v)).clone();
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        int[] at = new int[2];
        onMain(() -> v.getLocationOnScreen(at));
        float d = app.getResources().getDisplayMetrics().density;
        float x0 = at[0] + dots[dot * 2], y0 = at[1] + dots[dot * 2 + 1];
        long down = SystemClock.uptimeMillis();
        put(down, MotionEvent.ACTION_DOWN, x0, y0);
        Thread.sleep(120);
        for (int i = 1; i <= 12; i++) {
            put(down, MotionEvent.ACTION_MOVE, x0 + dxDp * d * i / 12f, y0 + dyDp * d * i / 12f);
            Thread.sleep(35);
        }
        Thread.sleep(150);
        put(down, MotionEvent.ACTION_UP, x0 + dxDp * d, y0 + dyDp * d);
    }

    private static void put(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (!MotionEmu.ins().getUiAutomation().injectInputEvent(e, true)) MotionEmu.log("INFO  a touch was not taken");
        e.recycle();
    }

    private Bitmap[] frames(FaditorProject film) throws Exception {
        Bitmap[] out = new Bitmap[TIMES.length];
        File f = KeyframesFilmTest.export(app, film);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < out.length; i++) {
                Bitmap b = r.getFrameAtTime(TIMES[i] * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                assertTrue("the film has a frame at " + TIMES[i] + " ms", b != null);
                out[i] = MotionOrderParityTest.halved(b);
            }
        } finally {
            r.release();
        }
        if (!f.delete()) MotionEmu.log("INFO  could not delete " + f.getName());
        return out;
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : ": " + got));
        if (!ok) wrong.add(what + ": " + got);
    }

    private static List<AccessibilityNodeInfo> named(String words) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        android.app.UiAutomation ui = MotionEmu.ins().getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
        if (info != null && (info.flags & android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
        }
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (android.view.accessibility.AccessibilityWindowInfo w : ui.getWindows()) if (w.getRoot() != null) roots.add(w.getRoot());
        if (roots.isEmpty() && ui.getRootInActiveWindow() != null) roots.add(ui.getRootInActiveWindow());
        for (AccessibilityNodeInfo root : roots) {
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) {
                if (words.contentEquals(String.valueOf(n.getText())) || words.contentEquals(String.valueOf(n.getContentDescription()))) out.add(n);
            }
        }
        return out;
    }

    private static void press(String words, int which) {
        int i = 0;
        for (AccessibilityNodeInfo n : named(words)) {
            for (AccessibilityNodeInfo c = n; c != null; c = c.getParent()) {
                if (!c.isClickable()) continue;
                if (i++ == which && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                break;
            }
        }
        throw new AssertionError("nothing to press says " + words);
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(Locale.US, "%02d-%s", ++shots, what.replace(' ', '-')));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }

    /** Two seconds of film, then two of a square still that is shrunk, moved and turned. */
    private void project() throws Exception {
        p = new FaditorProject("TEST-bendmain");
        File f = new File(app.getCacheDir(), "TEST_bendmain_film.mp4");
        if (!f.exists()) MotionFootageTransitionTest.film(f, 640, 360, 60, true);
        Clip film = new Clip(Uri.fromFile(f), 2000);
        film.setInPointMs(0);
        film.setOutPointMs(2000);
        film.setAudioMuted(true);
        p.getTimeline().addClip(film);

        File art = new File(app.getCacheDir(), "TEST_bendmain_grid.png");
        Bitmap b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                q.setColor((x + y) % 2 == 0 ? 0xFFE8C23C : 0xFF2C5AA0);
                c.drawRect(x * 50, y * 50, x * 50 + 50, y * 50 + 50, q);
            }
        }
        q.setColor(0xFFC83C50);
        c.drawCircle(200, 200, 60, q);
        try (FileOutputStream o = new FileOutputStream(art)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip still = new Clip(Uri.fromFile(art), 2000);
        still.setSourceDurationMs(60_000L);
        still.setImageClip(true);
        still.setAudioMuted(true);
        still.setOutPointMs(2000);
        still.setSpineCenter(0.42f, 0.55f);
        still.setSpineScale(0.7f);
        still.setSpineRotationDeg(12f);
        p.getTimeline().addClip(still);
    }
}
