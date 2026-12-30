package com.fadcam.looks;

import static com.fadcam.looks.Look.byId;
import static com.fadcam.looks.Look.main;
import static com.fadcam.looks.Look.sleep;

import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicReference;

/**
 * W1-P115 (early Studio menus brought up to the newer drawers), looked at on a phone: each menu opened by a finger on
 * one full TEST project (a picture clip, a silent film with two transcript versions, captions, sprites, a picture in a
 * picture, bookmarks) and photographed. Silent: nothing is played. The project is removed at the end.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioMenusLooksTest {
    private static final String ID = "TEST-owed-menus";
    private final Look look = new Look("menus");
    private ActivityScenario<FaditorEditorActivity> editor;
    private FaditorEditorActivity a;

    @Test public void everyStudioMenuIsPictured() throws Exception {
        ProjectStorage storage = new ProjectStorage(Look.app());
        android.content.SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", android.content.Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        try {
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();   // its card covers the timeline
            seed(storage);
            walk();
        } catch (Throwable t) {
            look.fail("walk", String.valueOf(t));
        } finally {
            close();
            storage.delete(ID);
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
    }

    private void walk() throws Exception {
        open();
        look.step("studio", () -> look.shot("studio"));
        menu("add-media", () -> look.tap(look.waitFor("Add", v -> byId(a, "tool_add_asset") == v, 5000)));
        menu("canvas", () -> tool("Film shape"));
        look.step("snapping", () -> {
            View magnet = look.waitFor("magnet", v -> byId(a, "btn_soft_snap") == v, 5000);
            look.hold(magnet, 900, null);
            sleep(1500);
            look.shot("snapping");
            Look.back();
        });
        menu("loop", () -> tool("Loop"));
        menu("move", () -> tool("Move"));
        menu("bookmarks", () -> look.tap(look.wantPart("Open the marks list", 5000)));

        open();
        look.step("effects", () -> {
            // the second piece (the still) carries an effect card, so its stack has the Follow and Blend rows
            Look.call(a, "selectSegment", 1);
            sleep(1200);
            tool("Adjustment");
            look.shot("effects");
            look.tree("effects");
        });
        look.step("follow-music", () -> {
            look.tap(look.want("Off", 5000));
            look.shot("follow-music");
            Look.back();
        });
        look.step("follow-object", () -> {
            look.tap(look.wantPart("An object", 5000));
            look.shot("follow-object");
            Look.back();
        });

        open();
        look.step("sprite-palette", () -> {
            tool("Sprites");
            look.shot("sprite-palette");
        });
        look.step("sprite-track-menu", () -> {
            look.tap(look.want("More", 5000));
            look.shot("sprite-track-menu");
            Look.back();
        });

        open();
        look.step("transition-bar", () -> {
            tool("Transitions");
            look.tap(look.waitFor("a cross dissolve card",
                    v -> byId(a, "transition_cross_dissolve") == v, 5000));
            sleep(2500);
            if (byId(a, "transition_inspector_type") == null || !shown(byId(a, "transition_inspector_type"))) tool("Transitions");
            look.shot("transition-bar");
        });
        look.step("transition-types", () -> {
            look.tap(look.waitFor("the type pill", v -> byId(a, "transition_inspector_type") == v, 5000));
            sleep(1500);
            look.shot("transition-types");
            Look.back();
        });

        open();
        look.step("transcript", () -> {
            tool("Transcript");
            look.shot("transcript");
        });
        look.step("version-menu", () -> {
            look.hold(look.wantPart("TEST second listen", 8000), 900, null);
            sleep(1500);
            look.shot("version-menu");
            Look.back();
        });
        look.step("word-drawer", () -> {
            // the words are drawn by one view: hold on the first word, where the view itself says it laid it
            View panel = look.waitFor("the transcript panel",
                    v -> v.getClass().getSimpleName().equals("TranscriptPanelView"), 8000);
            Rect r = Look.placeNow(panel);
            float[] wx = (float[]) Look.get(panel, "wordX"), wy = (float[]) Look.get(panel, "wordY"),
                    ww = (float[]) Look.get(panel, "wordW");
            float x = r.left + wx[0] + ww[0] / 2f, y = r.top + wy[0] - (Integer) Look.get(panel, "scrollY") + 20;
            long t = android.os.SystemClock.uptimeMillis();
            Look.touch(t, android.view.MotionEvent.ACTION_DOWN, x, y);
            sleep(900);
            Look.touch(t, android.view.MotionEvent.ACTION_UP, x, y);
            sleep(1500);
            look.shot("word-drawer");
            Look.back();
        });

        open();
        look.step("editor-settings", () -> {
            tool("Settings");
            sleep(3000);
            look.shot("settings");
            look.tree("settings");
        });
        look.step("settings-hold-bubble", () -> {
            View row = look.want("Tall column", 8000);
            look.hold(row, 1500, () -> look.shot("settings-held"));
            sleep(2500);
            look.shot("settings-after-hold");
            Look.back();
        });

        open();
        menu("captions-drawer", () -> tool("Captions"));

        open();
        look.step("caption-keyframes-drawer", () -> {
            sleep(3000);
            look.shot("caption-on-picture");
            // the drawer's own opener (the two-taps gesture on the caption is not what is being looked at here)
            Look.call(a, "openCaptionKeyframeDrawer");
            sleep(2500);
            View[] drawer = new View[1];
            main(() -> drawer[0] = Look.first(v -> byId(a, "caption_keyframe_drawer") == v));
            look.shot("caption-drawer");
            if (drawer[0] == null) throw new AssertionError("the caption keyframes drawer did not open");
            // Armed: the previous / next / delete tiles only show once there is a keyframe to work on.
            View[] arm = new View[1];
            main(() -> arm[0] = byId(a, "caption_kf_arm"));
            look.tap(arm[0]);
            sleep(2000);
            look.shot("caption-drawer-armed");
            look.tree("caption-drawer-armed");
        });
    }

    // ── helpers ─────────────────────────────────────────────────────────

    /** One menu: open it, picture it, Back. */
    private void menu(String name, Look.Body openIt) {
        look.step(name, () -> {
            openIt.run();
            sleep(1500);
            look.shot(name);
            Look.back();
        });
    }

    private static boolean shown(View v) {
        boolean[] s = new boolean[1];
        main(() -> s[0] = v != null && v.isShown());
        return s[0];
    }

    /** A tool on the bottom strip, scrolled into view and tapped. */
    private void tool(String label) {
        View[] hit = new View[1];
        long end = System.currentTimeMillis() + 8000;
        String id = "tool_" + label.toLowerCase(java.util.Locale.ROOT);
        while (hit[0] == null && System.currentTimeMillis() < end) {
            main(() -> {
                View byName = byId(a, id);
                if (byName != null && byName.isShown()) { hit[0] = byName; return; }
                int lowest = -1;
                for (View root : Look.roots()) {
                    java.util.ArrayList<View> found = new java.util.ArrayList<>();
                    root.findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
                    for (View v : found) {
                        if (!(v instanceof TextView) || !v.isShown() || !label.contentEquals(((TextView) v).getText())) continue;
                        Rect r = Look.place(v);
                        if (r.top > lowest) { lowest = r.top; hit[0] = v; }
                    }
                }
            });
            if (hit[0] == null) sleep(300);
        }
        if (hit[0] == null) throw new AssertionError("no tool called " + label);
        main(() -> hit[0].requestRectangleOnScreen(new Rect(0, 0, hit[0].getWidth(), hit[0].getHeight()), true));
        sleep(700);
        look.tap(hit[0]);
        sleep(2000);
    }

    /** A fresh editor on the TEST project (drawers from the last group are gone). */
    private void open() {
        close();
        Intent it = new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, ID);
        editor = ActivityScenario.launch(it);
        AtomicReference<FaditorEditorActivity> ref = new AtomicReference<>();
        editor.onActivity(ref::set);
        a = ref.get();
        sleep(5000);
        // an earlier crash's "Send this crash report?" card stays over the editor: "Not now", never "Send"
        main(() -> {
            View later = Look.first(v -> Look.says(v, "Not now", true));
            if (later != null) { later.performClick(); look.info("a crash-report card was waiting; answered Not now"); }
        });
        sleep(800);
    }

    private void close() {
        if (editor == null) return;
        try { editor.close(); } catch (Throwable t) { look.info("the editor did not close cleanly: " + t); }
        editor = null;
    }

    private void seed(ProjectStorage storage) throws Exception {
        File dir = storage.projectDir(ID);
        dir.mkdirs();
        MotionFootageTransitionTest.film(new File(dir, "TEST_film.mp4"), 720, 1480, 180);
        try (InputStream in = asset("sheet.png"); OutputStream out = new FileOutputStream(new File(dir, "sheet.png"))) {
            copy(in, out);
        }
        ByteArrayOutputStream json = new ByteArrayOutputStream();
        try (InputStream in = asset("project.json")) { copy(in, json); }
        JSONObject d = new JSONObject(json.toString("UTF-8"));
        d.put("id", ID).put("name", ID);
        JSONObject t = d.getJSONObject("timeline");
        JSONObject still = t.getJSONArray("clips").getJSONObject(0);
        JSONObject film = new JSONObject(still.toString());
        film.put("id", "TEST-film").put("sourceUri", "project://TEST_film.mp4").put("imageClip", false)
                .put("inPointMs", 0).put("outPointMs", 6000).put("sourceDurationMs", 6000).put("captionsEnabled", true)
                .put("fx", new JSONObject().put("cards", new JSONArray()).put("nextSlot", 0));
        film.put("transcripts", new JSONArray()
                .put(version("tv1", "TEST first listen", "this", "is", "a", "test"))
                .put(version("tv2", "TEST second listen", "this", "was", "the", "test")));
        t.put("clips", new JSONArray().put(film).put(still));
        t.put("textOverlays", new JSONArray());   // the title lay over the caption and took its taps
        write(new File(dir, "project.json"), d.toString());
        JSONArray points = new JSONArray();
        Object[][] marks = { { "a", "Start", 0, 1 }, { "b", "Good take", 4000, 0 }, { "c", "Cut here", 8000, 2 } };
        for (Object[] m : marks) {
            points.put(new JSONObject().put("id", m[0]).put("name", m[1]).put("timeMs", m[2]).put("color", m[3]));
        }
        write(new File(dir, "timeline-marks.json"), new JSONObject().put("schemaVersion", 1).put("points", points)
                .put("regions", new JSONArray()).put("activeRegionId", JSONObject.NULL).put("loopEnabled", false).toString());
    }

    private static JSONObject version(String id, String label, String... words) throws Exception {
        JSONArray w = new JSONArray();
        for (int i = 0; i < words.length; i++) {
            w.put(new JSONObject().put("t", words[i]).put("s", i * 700).put("e", i * 700 + 650));
        }
        return new JSONObject().put("id", id).put("label", label).put("engine", "whisper").put("words", w);
    }

    private static InputStream asset(String name) throws Exception {
        return Look.ins().getContext().getAssets().open("owed-looks/" + name);
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    private static void write(File f, String s) throws Exception {
        try (OutputStream o = new FileOutputStream(f)) { o.write(s.getBytes("UTF-8")); }
    }
}
