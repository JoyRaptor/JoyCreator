package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Checklist item 8 (lane F, 12-05): the unsaved dot turns on only after a real edit; opening Export does not turn it on. Export
 * writes the character to a file to work from; on the audited build (c5048bb75) that save flipped the never-edited Topps's faint
 * dot to the room's gradient ("saved") with undo still grey. Here: the dot (its words and its fill) is the same before and after
 * Export opens and closes, and it does change after a real edit.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSaveDotTest {
    private AvatarRoomActivity room;

    @Test
    public void exportLeavesTheDotAloneAndAnEditMovesIt() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("save-dot");
        StringBuilder log = new StringBuilder("save dot\n");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (Export saves into the Joy folder first)
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            String[] before = dot();
            log.append("before Export: ").append(before[0]).append(" / ").append(before[1]).append('\n');

            ui(() -> call("openExport"));
            Emu.sleep(4000);                                                     // (the save runs on the folder thread, then the sheet)
            Emu.save(Emu.screen(), new File(out, "1-export-open.png"));
            String[] open = dot();
            log.append("Export open: ").append(open[0]).append(" / ").append(open[1]).append('\n');
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1500);
            String[] after = dot();
            log.append("after Export: ").append(after[0]).append(" / ").append(after[1]).append('\n');
            assertEquals("opening Export with no edit leaves the dot's words alone", before[0], open[0]);
            assertEquals("opening Export with no edit leaves the dot's colour alone", before[1], open[1]);
            assertEquals("closing Export leaves the dot alone too", before[1], after[1]);

            ui(() -> room.setSetting("blinkAuto", false, "a test edit"));
            Emu.sleep(600);
            String[] edited = dot();
            log.append("after an edit: ").append(edited[0]).append(" / ").append(edited[1]).append('\n');
            assertNotEquals("a real edit turns the dot on", before[1], edited[1]);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "dot.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /**
     * The auditor's case (43c4aee55): Topps opened from the menu with no edit showed the dot lit. A copy Export wrote, and an
     * older unmarked copy of the shipped Topps, both open with the faint fresh dot; a character that was edited and saved does not.
     */
    @Test
    public void openingAnUnchangedCharacterFromTheMenuKeepsItFaint() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("save-dot-menu");
        StringBuilder log = new StringBuilder("save dot, opened from the menu\n");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            String[] fresh = dot();
            log.append("fresh Topps: ").append(fresh[0]).append(" / ").append(fresh[1]).append('\n');

            ui(() -> call("openExport"));                                        // Export writes Topps to the folder to work from
            Emu.sleep(4000);
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1500);
            String exported = (String) field(room, "characterPath");
            log.append("Export wrote ").append(exported).append('\n');
            assertNotNull("Export wrote Topps into the folder", exported);

            String[] reopened = openFromMenu(exported);
            log.append("Export's copy opened from the menu: ").append(reopened[0]).append(" / ").append(reopened[1]).append('\n');
            Emu.save(Emu.screen(), new File(out, "1-opened-from-menu.png"));
            assertEquals("Topps opened from the menu with no edit keeps the faint fresh dot (words)", fresh[0], reopened[0]);
            assertEquals("Topps opened from the menu with no edit keeps the faint fresh dot (colour)", fresh[1], reopened[1]);

            String[] older = new String[1];                                      // a copy an older Export wrote, without the mark
            JoyRun.io(() -> {
                try {
                    older[0] = cc.joycreator.avatar.file.CharacterStore.save(app,
                            cc.joycreator.avatar.file.CharacterAssets.load(app, cc.joycreator.avatar.file.CharacterAssets.TOPPS), null);
                } catch (Exception e) {
                    log.append("older copy: ").append(e).append('\n');
                }
            });
            assertNotNull("an unmarked copy of Topps is in the folder", older[0]);
            String[] olderOpened = openFromMenu(older[0]);
            log.append("unmarked copy opened: ").append(olderOpened[0]).append(" / ").append(olderOpened[1]).append('\n');
            assertEquals("an unchanged older copy of Topps opens faint too", fresh[1], olderOpened[1]);

            ui(() -> room.setSetting("blinkAuto", false, "a test edit"));        // edited and saved: not fresh any more
            Emu.sleep(600);
            ui(() -> room.saveNow());
            Emu.sleep(3000);
            String saved = (String) field(room, "characterPath");
            String[] editedOpened = openFromMenu(saved);
            log.append("edited copy opened: ").append(editedOpened[0]).append(" / ").append(editedOpened[1]).append('\n');
            assertNotEquals("an edited, saved character does not open as fresh", fresh[1], editedOpened[1]);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "dot.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** The auditor's second case (b2d4545ed): into a scene and back to the Empty scene, no edit, and the dot lit purple. */
    @Test
    public void aSceneAndBackToEmptyLeavesTheDotAlone() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("save-dot-scene");
        StringBuilder log = new StringBuilder("save dot, a scene and back\n");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (a new scene is kept in the folder at once)
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            String[] fresh = dot();
            log.append("fresh Topps: ").append(fresh[0]).append(" / ").append(fresh[1]).append('\n');
            ui(() -> call("openExport"));                                        // the folder gets its own Topps (the menu's Topps card then opens it)
            Emu.sleep(4000);
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1500);
            final String toppsFile = (String) field(room, "characterPath");
            log.append("Export wrote ").append(toppsFile).append('\n');
            assertNotNull("Export wrote Topps into the folder", toppsFile);
            Object scenes = field(room, "sceneRoom");
            ui(() -> {
                try {
                    scenes.getClass().getMethod("create", String.class, String.class).invoke(scenes, "plain", "Dot test");
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            });
            Emu.sleep(5000);                                                     // (Topps walks in; the scene saves itself)
            String[] inScene = dot();
            log.append("in the scene: ").append(inScene[0]).append(" / ").append(inScene[1]).append('\n');
            cc.joycreator.avatar.file.CharacterStore.Entry[] card = {null};     // Menu > the Topps card (the folder's copy) with the scene open
            JoyRun.io(() -> {
                for (cc.joycreator.avatar.file.CharacterStore.Entry x : cc.joycreator.avatar.file.CharacterStore.list(app))
                    if (x.path.equals(toppsFile)) card[0] = x;
            });
            assertNotNull("the menu lists Topps", card[0]);
            ui(() -> room.openFromFolder(card[0]));
            long until = System.currentTimeMillis() + 45_000;
            while (!toppsFile.equals(field(room, "characterPath")) && System.currentTimeMillis() < until) Emu.sleep(500);
            Emu.sleep(1500);
            String[] picked = dot();
            log.append("Menu > Topps in the scene: ").append(picked[0]).append(" / ").append(picked[1]).append('\n');
            Emu.save(Emu.screen(), new File(out, "0-menu-topps-in-scene.png"));
            assertEquals("Menu > Topps with a scene open and no edit keeps the dot faint (words)", fresh[0], picked[0]);
            assertEquals("Menu > Topps with a scene open and no edit keeps the dot faint (colour)", fresh[1], picked[1]);
            ui(() -> {                                                           // the Empty scene card: SceneUi closes the scene
                try {
                    scenes.getClass().getMethod("close", boolean.class).invoke(scenes, true);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            });
            Emu.sleep(4000);
            String[] back = dot();
            log.append("back to Empty: ").append(back[0]).append(" / ").append(back[1]).append('\n');
            Emu.save(Emu.screen(), new File(out, "1-back-to-empty.png"));
            assertEquals("a scene with no edit leaves the dot's colour alone", fresh[1], inScene[1]);
            assertEquals("back to the Empty scene with no edit, the dot is still faint (words)", fresh[0], back[0]);
            assertEquals("back to the Empty scene with no edit, the dot is still faint (colour)", fresh[1], back[1]);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "dot.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** Opens Pip first (another character on the stage), then the file at {@code path} as the menu's folder list does. */
    private String[] openFromMenu(String path) throws Exception {
        ui(() -> room.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.PIP));
        Emu.sleep(2500);
        cc.joycreator.avatar.file.CharacterStore.Entry[] e = {null};
        JoyRun.io(() -> {
            for (cc.joycreator.avatar.file.CharacterStore.Entry x : cc.joycreator.avatar.file.CharacterStore.list(Emu.ins().getTargetContext()))
                if (x.path.equals(path)) e[0] = x;
        });
        assertNotNull("the menu lists " + path, e[0]);
        ui(() -> room.openFromFolder(e[0]));
        long until = System.currentTimeMillis() + 45_000;                       // (Pip is faint too: wait for the file to be on the stage)
        while (!path.equals(field(room, "characterPath")) && System.currentTimeMillis() < until) Emu.sleep(500);
        assertEquals("the file opened from the menu is the character on the stage", path, field(room, "characterPath"));
        Emu.sleep(800);
        return dot();
    }

    /** Runs {@code r} on a plain thread and waits (folder reads stay off the main thread). */
    private static final class JoyRun {
        static void io(Runnable r) throws InterruptedException {
            Thread t = new Thread(r);
            t.start();
            t.join(30_000);
        }
    }

    /** {words, fill colour} of the dot by the name. */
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
