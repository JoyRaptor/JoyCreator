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
