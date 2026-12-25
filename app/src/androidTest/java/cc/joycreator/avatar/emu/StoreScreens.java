package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Before;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.textlab.TextLabActivity;

/**
 * SH2-g: raw screens for the store pictures, with our own content only (Topps, our own painting, our own words, the demo song).
 * Not a check of anything: its three classes run only when asked for by name (avatar-emulator.yml leaves them out of "all").
 * Pictures: files/avatar-emu/store. tools/show/compose_store_shots.py lays them out.
 */
abstract class StoreScreens extends EdgeChecks {
    private static final String WORDS = "FOXFIRE";

    @Before public void ready() {
        out = Emu.dir("store");
        Emu.turn();
        Emu.shell("settings put global sysui_demo_allowed 1");
        Emu.shell("settings put global hide_error_dialogs 1");
        Emu.shell("cmd overlay enable com.android.internal.systemui.navbar.gestural");     // no row of three buttons under the room
        Emu.sleep(4000);
        bar();
    }

    /** Android's own demo mode: noon, full battery, nothing waiting. */
    private static void bar() {
        for (String c : new String[]{"enter", "clock -e hhmm 1200", "battery -e level 100 -e plugged false",
                "network -e wifi show -e level 4 -e mobile hide", "notifications -e visible false"})
            Emu.shell("am broadcast -a com.android.systemui.demo -e command " + c);
    }

    private void take(String name) throws Exception {
        bar();
        Emu.sleep(2500);
        shot(name);
    }

    // ---- a character ---------------------------------------------------------------------------------

    void topps() throws Exception {
        AvatarRoomActivity a = open(AvatarRoomActivity.class, new Intent());
        View root = ui(() -> a.getWindow().getDecorView());
        until(60_000, () -> desc(root, "The director") != null);
        Emu.closeFirstRunDoor(a);
        tap(root, "Perform");
        Emu.sleep(5000);
        take("avatar_0_rest");
        int w = root.getWidth(), h = root.getHeight();
        boolean wide = w > h;
        step("close", () -> {
            noHelp(a);
            Object in = get(a, "inputs");
            if (!wide) {
                pinch(w * .5f, h * .36f, w * .07f, w * .145f);
                Emu.sleep(1500);
                take("avatar_1_close");
                held("avatar_2_wave", w * .33f, h * .43f, w * .17f, h * .26f);
            }
            ui(() -> { call(in, "head", -.5, -.3); call(in, "talk", true); return null; });
            for (int i = 0; i < 4; i++) { Emu.sleep(380); shot("avatar_3_talk_" + i); }
            ui(() -> { call(in, "talk", false); call(in, "head", 0d, 0d); return null; });
        });
        step("scene", () -> {
            Emu.tap(desc(root, "The director"));
            Emu.sleep(800);
            tap(root, "Scene");
            Emu.sleep(900);
            Emu.tap(desc(root, "Make a new scene on a set"));
            Emu.sleep(1200);
            Emu.tapText("Meadow", 10_000);
            Emu.sleep(3000);
            tap(root, "Arrange");
            Emu.sleep(1200);
            Object room = get(a, "sceneRoom");
            File sky = file(a, "sunset.jpg");
            ui(() -> { call(room, "picturesChosen", "back", java.util.Collections.singletonList(Uri.fromFile(sky))); return null; });
            Emu.sleep(4000);
            cc.joycreator.avatar.scene.Scene sc = (cc.joycreator.avatar.scene.Scene) ui(() -> call(room, "scene"));
            String[] who = {null};
            for (int i = 0; i < sc.items().length(); i++) {
                org.json.JSONObject it = sc.items().getJSONObject(i);
                android.util.Log.i(Emu.TAG, "scene item " + it.toString().replaceAll("data:[^\"]{40,}", "...").substring(0, Math.min(300, it.toString().length())));
                if (it.optString("name").startsWith("Topps")) who[0] = it.optString("id");
            }
            if (who[0] == null) { tap(root, "+ Character"); Emu.sleep(2000); Emu.tapText("Topps", 15_000); Emu.sleep(4000); who[0] = String.valueOf(ui(() -> call(room, "selected"))); }
            ui(() -> {
                if (!wide) sc.shape("1:1");
                sc.item(who[0]).put("s", 1.85).put("x", wide ? 640 : 800).put("y", 1035);   // the stage is 1920 x 1080, the square frame its middle
                call(room, "select", who[0]);
                call(room, "edited");
                return null;
            });
            Emu.sleep(3000);
            take("avatar_5_arrange");
            tap(root, "Perform");
            Emu.sleep(1500);
            View chair = desc(root, "The director");
            if (chair != null) Emu.tap(chair);              // its card put away: the scene has the room
            Emu.sleep(2500);
            noHelp(a);
            take("avatar_6_scene");
            android.util.Log.i(Emu.TAG, "tips " + tips(room));
            Object in = get(a, "inputs");
            Emu.tap(desc(root, "The director"));            // the strip over the stage: who is in the scene, not which scene
            Emu.sleep(900);
            tap(root, "Character");
            Emu.sleep(900);
            Emu.tap(desc(root, "The director"));
            Emu.sleep(2500);
            String pre = wide ? "wide_" : "";
            ui(() -> {                                      // the strip slid along, as a finger would: from the scenes to who is in this one
                View e = find(root, v -> v instanceof TextView && v.isShown() && "Empty".contentEquals(((TextView) v).getText()));
                for (android.view.ViewParent q = e == null ? null : e.getParent(); q instanceof View; q = q.getParent())
                    if (q instanceof android.widget.HorizontalScrollView) { ((android.widget.HorizontalScrollView) q).fullScroll(View.FOCUS_RIGHT); break; }
                return null;
            });
            Emu.sleep(1500);
            shot(pre + "avatar_6_folded");
            Emu.tap(desc(root, "Record a pass"));           // a real take, for the strip
            for (int i = 0; i < 90; i++) {
                double t = i / 10d;
                boolean talk = i % 14 < 9;
                ui(() -> { call(in, "head", .55 * Math.sin(t * 1.7), -.25 * Math.cos(t * 2.3)); call(in, "talk", talk); return null; });
                Emu.sleep(100);
                noHelp(a);
                if (i % 6 == 5) shot(pre + "avatar_8_recording_" + i / 6);
            }
            ui(() -> { call(in, "talk", false); return null; });
            Emu.tap(desc(root, "Record a pass"));
            Emu.sleep(1500);
            noHelp(a);
            take(pre + "avatar_9_take");
            View play = desc(root, "Play the take");
            android.util.Log.i(Emu.TAG, "play " + play);
            if (play != null) {
                Emu.tap(play);
                for (int i = 0; i < 6; i++) { Emu.sleep(700); shot(pre + "avatar_9_playing_" + i); }
            }
            ui(() -> { call(in, "head", .5, -.3); call(in, "talk", true); return null; });
            for (int i = 0; i < 4; i++) { Emu.sleep(380); shot("avatar_7_scene_talk_" + i); }
            ui(() -> { call(in, "talk", false); return null; });
        });
        rest(a);
    }

    /** The line of help over the stage, put away for the picture. */
    private void noHelp(AvatarRoomActivity a) throws Exception {
        ui(() -> { ((View) get(a, "hintPill")).setAlpha(0f); return null; });
    }

    private static String tips(Object room) throws Exception {
        StringBuilder b = new StringBuilder();
        Object m = call(room, "handTips");
        if (m != null) for (java.util.Map.Entry<?, ?> e : ((java.util.Map<?, ?>) m).entrySet()) b.append(e.getKey()).append('=').append(java.util.Arrays.toString((double[]) e.getValue())).append(' ');
        return b.toString();
    }

    private static File file(Context c, String name) throws Exception {
        File f = new File(c.getCacheDir(), name);
        try (InputStream i = Emu.ins().getContext().getAssets().open("store/" + name); FileOutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[65536];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        }
        return f;
    }

    /** Two fingers apart round a point, from half-gap {@code g0} to {@code g1}. */
    private static void pinch(float x, float y, float g0, float g1) {
        long t = SystemClock.uptimeMillis();
        for (int i = -2; i <= 26; i++) {
            float g = g0 + (g1 - g0) * Math.max(0, Math.min(24, i)) / 24f;
            int act = i == -2 ? MotionEvent.ACTION_DOWN : i == -1 ? MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT
                    : i == 25 ? MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT : i == 26 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            int n = i == -2 || i == 26 ? 1 : 2;
            MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n];
            MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
            for (int k = 0; k < n; k++) {
                pp[k] = new MotionEvent.PointerProperties();
                pp[k].id = k;
                pp[k].toolType = MotionEvent.TOOL_TYPE_FINGER;
                pc[k] = new MotionEvent.PointerCoords();
                pc[k].x = x + (k == 0 ? -g : g);
                pc[k].y = y - (k == 0 ? g : -g) * 1.6f;
                pc[k].pressure = 1;
                pc[k].size = 1;
            }
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, n, pp, pc, 0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
            Emu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            Emu.sleep(18);
        }
    }

    /** A tablet lying down, 1920 x 1080: Play wants its pictures 16 by 9. */
    void tablet() {
        Emu.shell("wm size 1920x1080");
        Emu.shell("wm density 200");
        Emu.sleep(6000);
    }

    /** The stages stop before the room closes, as when it is left (AvatarSceneWalkTest, 12-11). */
    private static void rest(AvatarRoomActivity a) {
        try { ((android.opengl.GLSurfaceView) get(a, "glStage")).onPause(); } catch (Exception ignored) { }
        try { ((android.opengl.GLSurfaceView) get(get(a, "sceneRoom"), "gl")).onPause(); } catch (Exception ignored) { }
        Emu.sleep(800);
    }

    /** A finger pulls from here to there and stays while the picture is taken. */
    private void held(String name, float x0, float y0, float x1, float y1) throws Exception {
        long t0 = SystemClock.uptimeMillis();
        Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, x0, y0);
        for (int i = 1; i <= 24; i++) {
            Emu.sleep(25);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 24, y0 + (y1 - y0) * i / 24);
        }
        Emu.sleep(900);
        shot(name);
        Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x1, y1);
        Emu.sleep(1500);
    }

    // ---- a title -------------------------------------------------------------------------------------

    void titles() throws Exception {
        app.getSharedPreferences("textlab", Context.MODE_PRIVATE).edit().putBoolean("simple", true).commit();
        rests = false;                              // the little pictures of the looks are the point here: they are waited for
        for (String look : Emu.arg("titles", "blaze").split(",")) step(look, () -> {
            TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra("lookId", look).putExtra("words", WORDS));
            for (int i = 1; i <= Integer.parseInt(Emu.arg("waits", "11")); i++) {
                Emu.sleep(60_000);
                take("title_" + look + "_" + i);
            }
            ui(() -> { field(a.getClass(), "dirty").set(a, false); a.finish(); return null; });
            Emu.sleep(3000);
        });
    }

    // ---- a song --------------------------------------------------------------------------------------

    void music() throws Exception {
        for (String look : Emu.arg("songs", "disco-ocean,sound-city").split(",")) step(look, () -> {
            VisLabActivity v = open(VisLabActivity.class, new Intent().putExtra("vislab_look", look));
            for (int i = 1; i <= 4; i++) {
                Emu.sleep(35_000);
                take("music_" + look + "_" + i);
            }
            RoomPicks.still(v);
            ui(() -> { v.finish(); return null; });
            Emu.sleep(3000);
        });
    }

    // ---- the camera ----------------------------------------------------------------------------------

    /**
     * The cloud's camera only films a cartoon house, so our own picture (store/table.jpg: the painting on a painter's table) stands
     * where the camera's picture does; every button and the running take are the app's own.
     */
    void camera() throws Exception {
        com.fadcam.SharedPreferencesManager.getInstance(app).sharedPreferences.edit()
                .putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        com.fadcam.MainActivity a = open(com.fadcam.MainActivity.class, new Intent().putExtra("navigate_to_tab", 0));
        androidx.fragment.app.Fragment[] f = {null};
        until(40_000, () -> {
            for (androidx.fragment.app.Fragment x : a.getSupportFragmentManager().getFragments())
                if (x.getClass().getSimpleName().equals("CaptureFragment") && x.getView() != null) f[0] = x;
            return f[0] != null;
        });
        Emu.sleep(6000);
        take("camera_0_room");
        step("stand-in", () -> ui(() -> {
            View live = f[0].requireView().findViewById(com.fadcam.R.id.capture_texture);
            android.view.ViewGroup in = (android.view.ViewGroup) live.getParent();
            android.widget.ImageView i = new android.widget.ImageView(a);
            i.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            try (InputStream s = Emu.ins().getContext().getAssets().open("store/table.jpg")) {
                i.setImageBitmap(android.graphics.BitmapFactory.decodeStream(s));
            }
            in.addView(i, in.indexOfChild(live) + 1, live.getLayoutParams());
            return null;
        }));
        take("camera_1_room");
        step("full", () -> {
            ui(() -> call(f[0], "goFull", false));
            Emu.sleep(7000);
            ui(() -> call(get(f[0], "full"), "poke"));
            bar();
            shot("camera_2_full");
            ui(() -> f[0].requireView().findViewById(com.fadcam.R.id.capture_record).performClick());
            for (int i = 0; i < 4; i++) {
                Emu.sleep(5000);
                bar();
                ui(() -> call(get(f[0], "full"), "poke"));
                Emu.sleep(500);
                shot("camera_3_filming_" + i);
            }
            ui(() -> f[0].requireView().findViewById(com.fadcam.R.id.capture_record).performClick());
            Emu.sleep(3000);
        });
    }

    // ---- small helpers -------------------------------------------------------------------------------

    private static View desc(View root, String starts) {
        try {
            return ui(() -> find(root, v -> v.isShown() && v.getContentDescription() != null && v.getContentDescription().toString().startsWith(starts)));
        } catch (Exception e) {
            return null;
        }
    }

    private void tap(View root, String says) throws Exception {
        View[] b = {null};
        until(15_000, () -> (b[0] = clickable(root, says)) != null);
        if (b[0] == null) throw new AssertionError("no button " + says);
        Emu.tap(b[0]);
    }

    private static View clickable(View root, String says) {
        try {
            return ui(() -> find(root, v -> v instanceof TextView && v.isShown() && v.isClickable() && says.contentEquals(((TextView) v).getText())));
        } catch (Exception e) {
            return null;
        }
    }
}
