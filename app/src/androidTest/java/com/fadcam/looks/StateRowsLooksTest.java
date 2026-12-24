package com.fadcam.looks;

import static com.fadcam.looks.Look.call;
import static com.fadcam.looks.Look.main;
import static com.fadcam.looks.Look.sleep;
import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.FileProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.motion.emu.MotionOrderParityTest;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE rows still marked "phone check owed" that a cloud emulator can show (HYG5-a, 12-24). Made TEST projects only,
 * removed at the end; nothing is played; no picker, no AI model. Verdicts under {@code OwedLook}; unlike the other looks
 * classes each method also fails its run when a step failed. Pictures: owed-looks/state-*.
 *
 * <ul>
 * <li>"name an item in its Studio drawer (one Undo)": the sound drawer's header renamed by a finger.</li>
 * <li>"Studio marks: chapters from your bookmarks": the chip in the Marks drawer makes the regions, one Undo.</li>
 * <li>"effect titles bend in preview and export": a title with an effect and a bent mesh.</li>
 * <li>"Joybot ... In line or On top": the card under a made picture (the card is built from a local PNG, so no model is
 *     asked). Emulator only: the card speaks.</li>
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public final class StateRowsLooksTest {

    @Test public void namingAnItemInItsDrawerIsOneUndoStep() throws Exception {
        Look look = new Look("state-name");
        ProjectStorage storage = new ProjectStorage(Look.app());
        File tone = new File(Look.app().getCacheDir(), "TEST-state-tone.wav");
        wav(tone, 3);
        FaditorProject p = filmProject("TEST state rename", 2000);
        p.getTimeline().addAudioClip(new AudioClip(Uri.fromFile(tone), 3000));
        SharedPreferences ui = ui();
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ActivityScenario<FaditorEditorActivity> editor = null;
        try {
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
            if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
            editor = open(p.getId(), look);
            FaditorEditorActivity a = activity(editor);
            look.step("rename-in-drawer", () -> {
                AudioClip ac = project(a).getTimeline().getAudioClips().get(0);
                String was = ac.getLabel();
                call(a, "showAudioDrawer", ac);
                sleep(2500);
                String hint = Look.app().getString(R.string.drawer_rename_hint);
                View header = look.waitFor("the drawer's name header",
                        v -> v.isClickable() && hint.contentEquals(String.valueOf(v.getContentDescription())), 8000);
                int steps = undo(a).getUndoCount();
                look.tap(header);
                EditText box = (EditText) look.waitFor("the name box", v -> v instanceof EditText, 8000);
                main(() -> box.setText("TEST birdsong"));
                String rename = Look.app().getString(R.string.studio_ui_rename);
                look.tap(look.waitFor("the Rename button", v -> v.isClickable() && Look.says(v, rename, true), 8000));
                sleep(1500);
                look.shot("renamed");
                assertEquals("the sound has the typed name", "TEST birdsong", ac.getLabel());
                assertEquals("one undo step", steps + 1, undo(a).getUndoCount());
                look.wantPart("TEST birdsong", 3000);
                call(a, "performUndo");
                sleep(1000);
                assertEquals("Undo brings the old name back", was, project(a).getTimeline().getAudioClips().get(0).getLabel());
                call(a, "performRedo");
                sleep(2500);   // the autosave
                assertEquals("Redo names it again", "TEST birdsong", project(a).getTimeline().getAudioClips().get(0).getLabel());
            });
            editor.close();
            editor = null;
            sleep(1500);
            look.step("name-is-saved", () -> assertEquals("TEST birdsong",
                    storage.load(p.getId()).getTimeline().getAudioClips().get(0).getLabel()));
        } finally {
            if (editor != null) editor.close();
            storage.delete(p.getId());
            tone.delete();
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    @Test public void chaptersFromBookmarksMakesRegions() throws Exception {
        Look look = new Look("state-chapters");
        ProjectStorage storage = new ProjectStorage(Look.app());
        FaditorProject p = filmProject("TEST state chapters", 6000);
        SharedPreferences ui = ui();
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ActivityScenario<FaditorEditorActivity> editor = null;
        try {
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
            if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
            File marks = new File(storage.projectDir(p.getId()), "timeline-marks.json");
            JSONArray points = new JSONArray()
                    .put(new JSONObject().put("id", "a").put("name", "TEST one").put("timeMs", 2000).put("color", 1))
                    .put(new JSONObject().put("id", "b").put("name", "TEST two").put("timeMs", 4000).put("color", 2));
            write(marks, new JSONObject().put("schemaVersion", 1).put("points", points).put("regions", new JSONArray())
                    .put("activeRegionId", JSONObject.NULL).put("loopEnabled", false).toString());
            editor = open(p.getId(), look);
            FaditorEditorActivity a = activity(editor);
            look.step("chapters-from-bookmarks", () -> {
                assertEquals("no regions to start with", 0, regions(marks).length());
                look.tap(look.wantPart("Open the marks list", 8000));
                sleep(1500);
                String tab = Look.app().getString(R.string.timeline_marks_regions);
                look.tap(look.waitFor("the Regions tab", v -> startsWith(v, tab), 8000));
                sleep(1200);
                View chip = look.wantPart("Chapters from my bookmarks", 8000);
                scrollTo(chip);
                look.tap(chip);
                sleep(2500);
                look.shot("chapters");
                JSONArray r = regions(marks);
                assertEquals("Intro and one per bookmark: " + r, 3, r.length());
                assertEquals("Intro", r.getJSONObject(0).getString("name"));
                assertEquals(0, r.getJSONObject(0).getLong("inMs"));
                assertEquals("TEST one", r.getJSONObject(1).getString("name"));
                assertEquals(2000, r.getJSONObject(1).getLong("inMs"));
                assertEquals(4000, r.getJSONObject(1).getLong("outMs"));
                assertEquals("TEST two", r.getJSONObject(2).getString("name"));
                call(a, "performUndo");
                sleep(2500);
                assertEquals("one Undo takes them all", 0, regions(marks).length());
            });
        } finally {
            if (editor != null) editor.close();
            storage.delete(p.getId());
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    /**
     * The export of the bent title must differ from the export of the same title unbent (the old fault: a title with an
     * effect exported unbent), and the paused preview must be much closer to the bent export than the bend is large.
     */
    @Test public void aTitleWithAnEffectBendsInPreviewAndExport() throws Exception {
        Look look = new Look("state-bend");
        ProjectStorage storage = new ProjectStorage(Look.app());
        FaditorProject bent = titled("TEST state bend", true);
        FaditorProject flat = titled("TEST state flat", false);
        ActivityScenario<FaditorEditorActivity> editor = null;
        try {
            look.step("effect-title-bends", () -> {
                long ms = 500;
                Bitmap exBent = small(render(bent, ms)), exFlat = small(render(flat, ms));
                save(look, exBent, "export-bent.png");
                save(look, exFlat, "export-flat.png");
                double bend = inBox(exBent, exFlat);
                look.info("export bent vs flat: " + bend);
                if (bend <= 0.02) throw new AssertionError("the export does not bend the title (" + bend + ")");
            });
            look.step("preview-matches-export", () -> {
                long ms = 500;
                if (!storage.save(bent)) throw new AssertionError("the TEST project did not save");
                Bitmap exBent = small(render(bent, ms)), exFlat = small(render(flat, ms));
                try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(editorIntent(bent.getId()))) {
                    FaditorEditorActivity a = activity(sc);
                    sleep(4000);
                    seek(a, ms);
                    sleep(3000);
                    seek(a, ms);
                    sleep(6000);
                    look.shot("preview");
                    Bitmap preview = small(canvasOnScreen(a));
                    save(look, preview, "preview-bent.png");
                    double bend = inBox(exBent, exFlat), toBent = inBox(preview, exBent), toFlat = inBox(preview, exFlat);
                    look.info("bend " + bend + ", preview vs bent " + toBent + ", vs flat " + toFlat);
                    if (bend <= 0.02 || toBent >= 0.5 * bend || toBent >= toFlat) {
                        throw new AssertionError("the preview is not the bent export: bend " + bend
                                + ", preview vs bent " + toBent + ", preview vs flat " + toFlat);
                    }
                }
            });
        } finally {
            if (editor != null) editor.close();
            storage.delete(bent.getId());
            storage.delete(flat.getId());
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    @Test public void joybotPictureGoesInLineOrOnTop() throws Exception {
        Look look = new Look("state-joybot");
        if (!(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"))) {
            look.info("Joybot In line / On top NOT CHECKED: emulator only (the card speaks)");
            return;
        }
        ProjectStorage storage = new ProjectStorage(Look.app());
        File png = new File(Look.app().getCacheDir(), "TEST-state-picture.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(Color.MAGENTA);
        try (OutputStream o = new FileOutputStream(png)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        // a content address, as a saved picture has: the editor asks its type (a file address has none)
        Uri uri = FileProvider.getUriForFile(Look.app(), Look.app().getPackageName() + ".provider", png);
        SharedPreferences ui = ui();
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        String[] ids = new String[2];
        try {
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
            String[] buttons = { "On top", "In line" };
            for (int i = 0; i < 2; i++) {
                String button = buttons[i];
                boolean onTop = i == 0;
                FaditorProject p = filmProject("TEST state joybot " + button, 6000);
                ids[i] = p.getId();
                look.step(onTop ? "on-top" : "in-line", () -> {
                    if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
                    // From Studio, as a person opens him: the lobby's chat works on no project, so it has no In line / On top.
                    Look.app().startActivity(editorIntent(p.getId())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    sleep(6000);
                    Object studio = Look.resumed();
                    if (!(studio instanceof FaditorEditorActivity)) throw new AssertionError("Studio is not in front: " + studio);
                    View joybot = ((FaditorEditorActivity) studio).findViewById(R.id.btn_ai_assistant);
                    call(studio, "openJoybot", joybot, null);
                    sleep(5000);
                    // his own screen on a phone, a panel inside Studio on a wide window
                    Object chat = Look.resumed();
                    Object pane = chat instanceof ChatAssistantActivity ? Look.get(chat, "pane") : Look.get(studio, "chatPane");
                    if (pane == null) throw new AssertionError("Joybot's chat did not open: " + chat);
                    Constructor<?> saved = Class.forName("com.fadcam.ui.faditor.ai.joybot.JoybotPictures$Saved")
                            .getDeclaredConstructor(Uri.class, String.class, String.class);
                    saved.setAccessible(true);
                    call(pane, "showPictureCard", "TEST magenta", saved.newInstance(uri, "", png.getName()),
                            null, null, null, null, false);
                    sleep(2000);
                    View choice = look.want(button, 8000);
                    scrollTo(choice);
                    look.shot("card");
                    look.tap(choice);
                    sleep(8000);
                    Object front = Look.resumed();
                    if (!(front instanceof FaditorEditorActivity)) throw new AssertionError("Studio did not come back: " + front);
                    FaditorEditorActivity a = (FaditorEditorActivity) front;
                    look.shot(onTop ? "on-top" : "in-line");
                    int clips = project(a).getTimeline().getClipCount();
                    int layers = layers(project(a));
                    main(a::finish);
                    sleep(2000);
                    assertEquals("clips on the main track", onTop ? 1 : 2, clips);
                    assertEquals("layers over it", onTop ? 1 : 0, layers);
                });
            }
        } finally {
            Object front = Look.resumed();
            if (front instanceof android.app.Activity) main(((android.app.Activity) front)::finish);
            sleep(1500);
            for (String id : ids) if (id != null) storage.delete(id);
            png.delete();
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    // ── helpers ─────────────────────────────────────────────────────────

    private static SharedPreferences ui() {
        return Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
    }

    private static FaditorProject filmProject(String name, long ms) throws Exception {
        File film = new File(Look.app().getCacheDir(), "TEST-state-film.mp4");
        MotionFootageTransitionTest.film(film, 720, 1480, 180);
        FaditorProject p = new FaditorProject(name);
        Clip c = new Clip(Uri.fromFile(film), 6000);
        c.setOutPointMs(ms);
        p.getTimeline().addClip(c);
        return p;
    }

    private static FaditorProject titled(String name, boolean bend) throws Exception {
        File film = new File(Look.app().getCacheDir(), "TEST-state-bend-film.mp4");
        MotionFootageTransitionTest.film(film);
        FaditorProject p = new FaditorProject(name);
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        TextOverlayItem t = new TextOverlayItem("hello 2", Color.rgb(255, 230, 40), 0.5f, 0.84f, 0.22f, 0f);
        t.setLayerId("words");
        t.setTimeRange(0, 1900);
        t.getOrCreateFx().add("invert");
        if (bend) {
            MeshWarpSpec m = MeshWarpSpec.lattice(2);
            m.handles()[3] += 0.2f;
            t.setMesh(m);
        }
        p.getTimeline().addTextOverlay(t);
        p.getTimeline().getOrCreateTrackFlags("words").zIndex = 1;
        return p;
    }

    private static Intent editorIntent(String id) {
        return new Intent(Look.app(), FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id);
    }

    private static ActivityScenario<FaditorEditorActivity> open(String id, Look look) {
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(editorIntent(id));
        sleep(5000);
        // an earlier crash's "Send this crash report?" card stays over the editor: "Not now", never "Send"
        main(() -> {
            View later = Look.first(v -> Look.says(v, "Not now", true));
            if (later != null) { later.performClick(); look.info("a crash-report card was waiting; answered Not now"); }
        });
        sleep(800);
        return sc;
    }

    private static FaditorEditorActivity activity(ActivityScenario<FaditorEditorActivity> sc) {
        AtomicReference<FaditorEditorActivity> ref = new AtomicReference<>();
        sc.onActivity(ref::set);
        return ref.get();
    }

    private static FaditorProject project(FaditorEditorActivity a) { return (FaditorProject) Look.get(a, "project"); }

    private static UndoManager undo(FaditorEditorActivity a) { return (UndoManager) Look.get(a, "undoManager"); }

    private static int layers(FaditorProject p) {
        return p.getTimeline().getTextOverlays().size() + p.getTimeline().getOverlayClips().size()
                + p.getTimeline().getSpriteOverlays().size();
    }

    private static boolean startsWith(View v, String s) {
        CharSequence[] c = { v.getContentDescription(), v instanceof TextView ? ((TextView) v).getText() : null };
        for (CharSequence x : c) if (x != null && x.toString().trim().startsWith(s)) return true;
        return false;
    }

    private static void scrollTo(View v) {
        main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(700);
    }

    private static JSONArray regions(File marks) throws Exception {
        byte[] bytes = new byte[(int) marks.length()];
        try (FileInputStream in = new FileInputStream(marks)) {
            for (int at = 0, n; at < bytes.length && (n = in.read(bytes, at, bytes.length - at)) > 0; ) at += n;
        }
        return new JSONObject(new String(bytes, "UTF-8")).getJSONArray("regions");
    }

    private static void write(File f, String s) throws Exception {
        try (OutputStream o = new FileOutputStream(f)) { o.write(s.getBytes("UTF-8")); }
    }

    private static void save(Look look, Bitmap b, String name) throws Exception {
        try (OutputStream o = new FileOutputStream(new File(look.dir, name))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        look.say("LOOK  " + name);
    }

    /** A package-private helper of the motion emulator tests. */
    private static Object theirs(Class<?> c, String name, Object... args) throws Exception {
        for (Method m : c.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != args.length) continue;
            m.setAccessible(true);
            return m.invoke(null, args);
        }
        throw new AssertionError("no method " + c.getSimpleName() + "." + name);
    }

    private static Bitmap render(FaditorProject p, long ms) throws Exception {
        return (Bitmap) theirs(MotionFootageTransitionTest.class, "render", Look.app(), p, ms);
    }

    private static Bitmap small(Bitmap b) throws Exception {
        return (Bitmap) theirs(MotionOrderParityTest.class, "small", b);
    }

    private static void seek(FaditorEditorActivity a, long ms) {
        main(() -> {
            try {
                theirs(MotionOrderParityTest.class, "seek", a, ms);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    /** Where the title lies (lower middle of the 320x180 picture), below the film's moving block. */
    private static double inBox(Bitmap a, Bitmap b) throws Exception {
        int left = 38, top = 124, w = 243, h = 54;
        return (Double) theirs(MotionFootageTransitionTest.class, "differs",
                Bitmap.createBitmap(a, left, top, w, h), Bitmap.createBitmap(b, left, top, w, h));
    }

    /** The screen cut to the editor's canvas rect (as TextEntranceParityTest reads it). */
    private static Bitmap canvasOnScreen(FaditorEditorActivity a) {
        View layer = (View) Look.get(a, "overlayLayer");
        RectF rect = (RectF) call(a, "computeCanvasRect");
        Rect at = Look.placeNow(layer);
        Bitmap screen = Look.ins().getUiAutomation().takeScreenshot();
        return Bitmap.createBitmap(screen, at.left + Math.round(rect.left), at.top + Math.round(rect.top),
                Math.round(rect.width()), Math.round(rect.height()));
    }

    /** A plain 16-bit mono 48 kHz tone. */
    private static void wav(File f, int seconds) throws Exception {
        int rate = 48000, n = rate * seconds;
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) {
            o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + n * 2)); o.writeBytes("WAVEfmt ");
            o.writeInt(Integer.reverseBytes(16)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 1));
            o.writeInt(Integer.reverseBytes(rate)); o.writeInt(Integer.reverseBytes(rate * 2));
            o.writeShort(Short.reverseBytes((short) 2)); o.writeShort(Short.reverseBytes((short) 16));
            o.writeBytes("data"); o.writeInt(Integer.reverseBytes(n * 2));
            for (int i = 0; i < n; i++) o.writeShort(Short.reverseBytes((short) (8000 * Math.sin(2 * Math.PI * 440 * i / rate))));
        }
    }
}
