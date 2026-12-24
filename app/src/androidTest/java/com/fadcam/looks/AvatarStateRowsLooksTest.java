package com.fadcam.looks;

import static com.fadcam.looks.Look.call;
import static com.fadcam.looks.Look.main;
import static com.fadcam.looks.Look.sleep;
import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.emu.AvatarSendToStudioTest;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * STATE rows "Avatar room 'What is this?' picks a part's role, 'Pin it again' re-pins it" and "Avatar Studio character
 * files listed under Avatars" (HYG5-a, 12-24). Emulator only: it chooses the test folder through the system picker and
 * edits the room's built-in character, neither of which may happen on the owner's phone. The character file it saves is
 * removed at the end.
 */
@RunWith(AndroidJUnit4.class)
public final class AvatarStateRowsLooksTest {
    private final Look look = new Look("state-avatar");

    @Test public void roleRepinAndTheAvatarsShelf() throws Exception {
        if (!(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"))) {
            look.info("NOT CHECKED: emulator only (picks a folder, edits and saves a character)");
            return;
        }
        Context app = Look.app();
        String[] saved = {null};
        // A fresh emulator would show the intro instead of the Library; both marks are put back at the end.
        SharedPreferences prefs = SharedPreferencesManager.getInstance(app).sharedPreferences;
        boolean hadFirst = prefs.contains(Constants.FIRST_INSTALL_CHECKED_KEY);
        boolean hadDone = prefs.contains(Constants.COMPLETED_ONBOARDING_KEY);
        boolean first = prefs.getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false);
        boolean done = prefs.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false);
        try {
            prefs.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                    .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
            look.step("test-folder", () -> {
                Method choose = AvatarSendToStudioTest.class
                        .getDeclaredMethod("chooseFolder", Context.class, File.class, StringBuilder.class);
                choose.setAccessible(true);
                StringBuilder log = new StringBuilder();
                choose.invoke(null, app, look.dir, log);
                look.info(log.toString().replace('\n', ' '));
            });
            app.startActivity(new Intent(app, AvatarRoomActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            sleep(10_000);
            Object front = Look.resumed();
            if (!(front instanceof AvatarRoomActivity)) throw new AssertionError("the Avatar room is not in front: " + front);
            AvatarRoomActivity room = (AvatarRoomActivity) front;
            roleAndPins(room);
            look.step("character-saved", () -> {
                main(room::saveNow);
                long end = System.currentTimeMillis() + 20_000;
                while (saved[0] == null && System.currentTimeMillis() < end) {
                    saved[0] = (String) Look.get(room, "characterPath");
                    sleep(500);
                }
                if (saved[0] == null) throw new AssertionError("the character was not saved in the folder");
                look.info("saved as " + saved[0]);
            });
            main(room::finish);
            sleep(2500);
            look.step("listed-under-avatars", () -> {
                if (saved[0] == null) throw new AssertionError("no character file to look for");
                String file = saved[0].substring(saved[0].lastIndexOf('/') + 1);
                String name = file.replace(".character.json", "");
                app.startActivity(new Intent().setClassName(app.getPackageName(), "com.fadcam.ui.RoomDoorActivity")
                        .putExtra("room", "library-new")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                sleep(8000);
                View chip = look.wantPart(app.getString(R.string.library_kind_avatars), 15_000);
                scrollTo(chip);
                look.tap(chip);
                sleep(4000);
                look.shot("avatars");
                look.tree("avatars");
                look.wantPart(name, 20_000);
            });
        } finally {
            Activity front = Look.resumed();
            if (front != null) main(front::finish);
            if (saved[0] != null) {
                Look.ins().getUiAutomation().executeShellCommand("rm -f /sdcard/JoyTest/" + saved[0]).close();
            }
            SharedPreferences.Editor e = prefs.edit();
            if (hadFirst) e.putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, first);
            else e.remove(Constants.FIRST_INSTALL_CHECKED_KEY);
            if (hadDone) e.putBoolean(Constants.COMPLETED_ONBOARDING_KEY, done);
            else e.remove(Constants.COMPLETED_ONBOARDING_KEY);
            e.commit();
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    private void roleAndPins(AvatarRoomActivity room) {
        String[] id = {null};
        look.step("what-is-this-tail", () -> {
            call(room, "selectStage", 0);
            sleep(1500);
            main(() -> doc(room).walk((n, depth, parent) -> {
                if (id[0] != null || parent == null || "set".equals(parent.type) || !"art".equals(n.type)) return;
                if ((n.role == null || n.role.isEmpty()) && n.json.optJSONObject("swing") == null
                        && n.json.optString("img", "").length() > 0) id[0] = n.id;
            }));
            if (id[0] == null) throw new AssertionError("the built-in character has no plain drawing to name");
            call(room, "openPart", id[0]);
            sleep(2000);
            String label = label(room, id[0]);
            chip(room, app(R.string.avatar_what_is_this));
            sleep(1500);
            look.shot("what-is-it");
            look.tap(look.want("Tail (swings)", 8000));
            sleep(2500);
            look.shot("is-a-tail");
            assertEquals("tail", node(room, id[0]).role);
            if (node(room, id[0]).json.optJSONObject("swing") == null) throw new AssertionError("no swing pins were guessed");
            assertEquals(Look.app().getString(R.string.avatar_step_role, label, "Tail (swings)"), undoName(room));
        });
        look.step("pin-it-again", () -> {
            if (id[0] == null || !"tail".equals(node(room, id[0]).role)) throw new AssertionError("no tail to re-pin");
            // lose the pins, as a part that has none has: the button must bring them back
            CharacterDoc.Node bare = node(room, id[0]);   // node() goes to the main thread itself: not inside main()
            main(() -> bare.json.remove("swing"));
            call(room, "openPart", id[0]);
            sleep(2000);
            String label = label(room, id[0]);
            chip(room, app(R.string.avatar_pin_again));
            sleep(2500);
            look.shot("pinned-again");
            if (node(room, id[0]).json.optJSONObject("swing") == null) throw new AssertionError("Pin it again made no pins");
            assertEquals(Look.app().getString(R.string.avatar_step_guess_pins, label), undoName(room));
            call(Look.get(room, "edit"), "undo");
            sleep(1500);
            if (node(room, id[0]).json.optJSONObject("swing") != null) throw new AssertionError("Undo did not take the pins back");
        });
        look.step("put-the-part-back", () -> {
            call(Look.get(room, "edit"), "undo");
            sleep(1500);
            if (id[0] != null && "tail".equals(node(room, id[0]).role)) throw new AssertionError("the role was not undone");
        });
    }

    private static String app(int id) { return Look.app().getString(id); }

    private static CharacterDoc doc(AvatarRoomActivity room) { return (CharacterDoc) Look.get(room, "character"); }

    private static CharacterDoc.Node node(AvatarRoomActivity room, String id) {
        CharacterDoc.Node[] n = new CharacterDoc.Node[1];
        main(() -> n[0] = doc(room).find(id));
        if (n[0] == null) throw new AssertionError("the part " + id + " is gone");
        return n[0];
    }

    private static String label(AvatarRoomActivity room, String id) {
        CharacterDoc.Node n = node(room, id);
        return n.name.isEmpty() ? n.id : n.name;
    }

    private static String undoName(AvatarRoomActivity room) { return (String) call(Look.get(room, "edit"), "undoName"); }

    /** A chip on the part's card, brought into view and pressed. */
    private void chip(AvatarRoomActivity room, String words) {
        View parts = (View) Look.get(room, "parts");
        View[] hit = new View[1];
        main(() -> hit[0] = Look.firstIn(parts, v -> Look.says(v, words, true)));
        if (hit[0] == null) throw new AssertionError("the part's card has no '" + words + "'");
        scrollTo(hit[0]);
        View[] press = {hit[0]};
        main(() -> {
            while (!press[0].hasOnClickListeners() && press[0].getParent() instanceof View) press[0] = (View) press[0].getParent();
            press[0].performClick();
        });
    }

    private static void scrollTo(View v) {
        main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(700);
    }
}
