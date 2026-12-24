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
        Emu.sleep(1200);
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
        step("poses", () -> {
            // where his hand and head are on the stage, as parts of the screen; each pull is held while the picture is taken
            held("avatar_1_hand_up", w * .29f, h * .395f, w * .16f, h * .24f);
            held("avatar_2_head", w * .33f, h * .22f, w * .42f, h * .16f);
            held("avatar_3_hand_other", w * .47f, h * .40f, w * .66f, h * .27f);
            Object in = get(a, "inputs");
            ui(() -> { call(in, "head", .55, -.35); call(in, "talk", true); return null; });
            for (int i = 0; i < 3; i++) { Emu.sleep(420); take("avatar_4_talk_" + i); }
            held("avatar_5_talk_and_wave", w * .29f, h * .395f, w * .15f, h * .22f);
            ui(() -> { call(in, "talk", false); return null; });
            cc.joycreator.avatar.perform.Walker k = (cc.joycreator.avatar.perform.Walker) get(a, "walker");
            ui(() -> { k.grab(0, 0); k.tx = 60; return null; });
            for (int i = 0; i < 4; i++) { Emu.sleep(260); shot("avatar_6_walk_" + i); }
            ui(() -> { k.release(); return null; });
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
            File sky = new File(a.getCacheDir(), "sunset.jpg");
            try (InputStream i = Emu.ins().getContext().getAssets().open("store/sunset.jpg"); FileOutputStream o = new FileOutputStream(sky)) {
                byte[] b = new byte[65536];
                for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
            }
            Object scene = get(a, "sceneRoom");
            ui(() -> { call(scene, "picturesChosen", "back", java.util.Collections.singletonList(Uri.fromFile(sky))); return null; });
            Emu.sleep(4000);
            take("avatar_7_backdrop");
            tap(root, "+ Character");
            Emu.sleep(2000);
            Emu.tapText("Topps", 15_000);
            Emu.sleep(4000);
            take("avatar_8_topps_in");
            tap(root, "Perform");
            Emu.sleep(3000);
            take("avatar_9_perform");
        });
        rest(a);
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
        for (String look : Emu.arg("titles", "blaze,gold-crown").split(",")) step(look, () -> {
            TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra("lookId", look).putExtra("words", WORDS));
            for (int i = 1; i <= Integer.parseInt(Emu.arg("waits", "5")); i++) {
                Emu.sleep(60_000);
                take("title_" + look + "_" + i);
            }
            ui(() -> { field(a.getClass(), "dirty").set(a, false); a.finish(); return null; });
            Emu.sleep(3000);
        });
    }

    // ---- a song --------------------------------------------------------------------------------------

    void music() throws Exception {
        for (String look : Emu.arg("songs", "sound-city,disco-ocean,outrun").split(",")) step(look, () -> {
            VisLabActivity v = open(VisLabActivity.class, new Intent().putExtra("vislab_look", look));
            for (int i = 1; i <= 3; i++) {
                Emu.sleep(25_000);
                take("music_" + look + "_" + i);
            }
            RoomPicks.still(v);
            ui(() -> { v.finish(); return null; });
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
