package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Lane Q (12-06): in a scene, Undo takes back a change to the character in hand. The auditor on the Note 9 (b2f494614): in New
 * scene 3, Perform, Never still off (dot amber), Undo: both history buttons grey, Never still stayed OFF and the dot went purple
 * (autosaved): the change was kept with no way back. The room's Undo walked the scene's own history while a scene was open, and
 * the character's change was never in it. The pilot (al-scene-ui.js arranging()) walks the scene's history only while the scene is
 * being arranged; on Perform it is the character's own.
 *
 * <p>Here: a scene, Perform, Never still tapped off, Undo tapped: Never still is on again, Redo offers it back, Undo has nothing
 * left, and the dot is as it was before the change, also after the autosave's moment has passed. Then once more with the
 * autosave allowed to keep the change first: Undo still takes it back, and the file is saved again without it.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneUndoTest {
    private AvatarRoomActivity room;

    @Test
    public void undoInASceneTakesBackTheCharactersChange() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("scene-undo");
        StringBuilder log = new StringBuilder("scene undo\n");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (a new scene is kept in the folder at once)
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Object scenes = field(room, "sceneRoom");
            ui(() -> invoke(scenes, "create", new Class<?>[]{String.class, String.class}, "plain", "Undo test"));
            long until = System.currentTimeMillis() + 45_000;                   // (Topps walks in and is taken in hand)
            while (hand(scenes) == null && System.currentTimeMillis() < until) Emu.sleep(500);
            assertNotNull("the scene has someone in hand", hand(scenes));
            ui(() -> call("selectStage", 3));                                    // Perform, as the auditor
            Emu.sleep(2000);
            assertTrue("the scene is open", (Boolean) invoke(scenes, "isOpen", new Class<?>[0]));
            assertEquals("the room is on Perform", 3, field(room, "stageIndex"));

            String[] before = dot();
            boolean was = neverStill();
            log.append("in hand ").append(hand(scenes)).append(", Never still ").append(was).append(", dot ").append(before[0]).append(" / ").append(before[1]).append('\n');
            assertTrue("Never still starts on (as Topps ships)", was);
            Emu.save(Emu.screen(), new File(out, "0-perform-in-scene.png"));

            // 1. the auditor's steps: Never still off, then Undo straight away
            TextView chip = chip(app.getString(com.fadcam.R.string.avatar_never_still));
            ui(chip::performClick);
            Emu.sleep(600);
            String[] changed = dot();
            log.append("Never still tapped: ").append(neverStill()).append(", dot ").append(changed[0]).append(" / ").append(changed[1])
                    .append(", undo '").append(undoWords()).append("'\n");
            assertEquals("tapping Never still turns it off", false, neverStill());
            assertNotEquals("the change lights the dot", before[1], changed[1]);
            assertTrue("Undo is live after the change", alpha("undoButton") > 0.9f);
            Emu.save(Emu.screen(), new File(out, "1-never-still-off.png"));

            Emu.tap((View) field(room, "undoButton"));
            Emu.sleep(800);
            String[] undone = dot();
            log.append("Undo: Never still ").append(neverStill()).append(", dot ").append(undone[0]).append(" / ").append(undone[1])
                    .append(", undo alpha ").append(alpha("undoButton")).append(", redo alpha ").append(alpha("redoButton"))
                    .append(", redo '").append(redoName()).append("'\n");
            Emu.save(Emu.screen(), new File(out, "2-undone.png"));
            assertEquals("Undo in a scene turns Never still back on", true, neverStill());
            assertNull("nothing is left to undo", undoName());
            assertNotNull("Redo offers the change back", redoName());
            assertTrue("the Redo button is live", alpha("redoButton") > 0.9f);
            assertTrue("the Undo button is grey", alpha("undoButton") < 0.5f);
            assertEquals("the dot is as before the change (words)", before[0], undone[0]);
            assertEquals("the dot is as before the change (colour)", before[1], undone[1]);
            Emu.sleep(3000);                                                     // past the autosave's moment: nothing was kept behind Undo's back
            String[] later = dot();
            log.append("3 s later: Never still ").append(neverStill()).append(", dot ").append(later[0]).append(" / ").append(later[1]).append('\n');
            assertEquals("Never still is still on after the autosave's moment", true, neverStill());
            assertEquals("the dot is still as before the change", before[1], later[1]);

            // 2. Redo, then Undo again: one press each
            Emu.tap((View) field(room, "redoButton"));
            Emu.sleep(800);
            assertEquals("Redo turns Never still off again", false, neverStill());
            assertNull("nothing is left to redo", redoName());
            Emu.tap((View) field(room, "undoButton"));
            Emu.sleep(800);
            assertEquals("Undo turns it on again", true, neverStill());

            // 3. the change kept by the autosave first, then Undo: still taken back, and kept again without it
            TextView again = chip(app.getString(com.fadcam.R.string.avatar_never_still));   // (Undo rebuilds the cards: the chip as shown now)
            ui(again::performClick);
            Emu.sleep(2000);                                                     // (the autosave runs 1.5 s after a change; the folder thread may be slow)
            long keptBy = System.currentTimeMillis() + 30_000;
            while (Boolean.TRUE.equals(field(room, "unsaved")) && System.currentTimeMillis() < keptBy) Emu.sleep(500);
            assertEquals("the autosave kept the change", false, field(room, "unsaved"));
            String[] kept = dot();
            log.append("off and autosaved: Never still ").append(neverStill()).append(", dot ").append(kept[0]).append(" / ").append(kept[1]).append('\n');
            assertEquals(false, neverStill());
            Emu.tap((View) field(room, "undoButton"));
            Emu.sleep(2000);
            long backBy = System.currentTimeMillis() + 30_000;
            while (Boolean.TRUE.equals(field(room, "unsaved")) && System.currentTimeMillis() < backBy) Emu.sleep(500);
            String[] back = dot();
            log.append("Undo after the autosave: Never still ").append(neverStill()).append(", dot ").append(back[0]).append(" / ").append(back[1])
                    .append(", unsaved ").append(field(room, "unsaved")).append('\n');
            Emu.save(Emu.screen(), new File(out, "3-undone-after-autosave.png"));
            assertEquals("Undo after an autosave still turns Never still back on", true, neverStill());
            assertNotNull("Redo offers it back", redoName());
            assertEquals("the undone state is kept in its turn (nothing left unsaved)", false, field(room, "unsaved"));
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "undo.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** The character in hand's Never still, as its settings hold it (on unless the file says off). */
    private boolean neverStill() throws Exception {
        boolean[] got = {true};
        Object doc = field(room, "character");
        ui(() -> {
            try {
                org.json.JSONObject json = (org.json.JSONObject) doc.getClass().getField("json").get(doc);
                org.json.JSONObject st = json.optJSONObject("settings");
                got[0] = st == null || st.optBoolean("idle", true);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
        return got[0];
    }

    private String undoName() throws Exception {
        Object e = field(room, "edit");
        return (String) e.getClass().getMethod("undoName").invoke(e);
    }

    private String redoName() throws Exception {
        Object e = field(room, "edit");
        return (String) e.getClass().getMethod("redoName").invoke(e);
    }

    private String undoWords() throws Exception {
        CharSequence d = ((View) field(room, "undoButton")).getContentDescription();
        return d == null ? "" : d.toString();
    }

    private float alpha(String button) throws Exception {
        View v = (View) field(room, button);
        float[] a = new float[1];
        ui(() -> a[0] = v.getAlpha());
        return a[0];
    }

    /** The shown chip with these words (Perform's "Alive by itself" row). */
    private TextView chip(String words) {
        TextView[] got = {null};
        ui(() -> got[0] = find(room.getWindow().getDecorView(), words));
        assertNotNull("Perform shows the " + words + " chip", got[0]);
        return got[0];
    }

    private static TextView find(View v, String words) {
        if (v instanceof TextView && v.isShown() && words.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = find(g.getChildAt(i), words);
                if (t != null) return t;
            }
        }
        return null;
    }

    private String hand(Object scenes) {
        String[] got = {null};
        ui(() -> got[0] = (String) invoke(scenes, "hand", new Class<?>[0]));
        return got[0];
    }

    /** {words, fill colour} of the dot by the name (as AvatarSaveDotTest). */
    private String[] dot() throws Exception {
        String[] got = new String[2];
        View v = (View) field(room, "saveDot");
        assertNotNull("the room has its save dot", v);
        ui(() -> {
            CharSequence d = v.getContentDescription();
            got[0] = d == null ? "" : d.toString();
            Drawable b = v.getBackground();
            if (b instanceof GradientDrawable) {
                GradientDrawable g = (GradientDrawable) b;
                int[] cs = android.os.Build.VERSION.SDK_INT >= 24 ? g.getColors() : null;
                if (cs != null) got[1] = "gradient " + Integer.toHexString(cs[0]);
                else got[1] = g.getColor() == null ? "?" : Integer.toHexString(g.getColor().getDefaultColor());
            } else got[1] = String.valueOf(b);
        });
        return got;
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private static Object invoke(Object o, String name, Class<?>[] types, Object... args) {
        try {
            return o.getClass().getMethod(name, types).invoke(o, args);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private void call(String method, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            throw new AssertionError("no method " + method);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
