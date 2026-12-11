package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Log;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity;
import cc.joycreator.avatar.intake.JoyBrushDoor;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * W1-P026 way back: a JoyBrush drawing pinned and opened in Avatar Studio (JoyBrush's stage, as AvatarExport makes it, with
 * the drawing's list name) becomes a character that remembers its drawing; the room's Menu shows "Back to the drawing", and
 * tapping it saves the character and asks for that same drawing in JoyBrush (on top of the JoyBrush screen under the room,
 * never a second one). A drawing gone from JoyBrush's list says so and nothing opens.
 *
 * <p>Planted fault ({@code -e fault nodrawing}, the test must then FAIL): the stage arrives without the drawing's name.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarBackToDrawingTest {
    private static final String TAG = Emu.TAG;
    private static final String NAME = "TEST Back";

    private AvatarRoomActivity room;

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private CharacterDoc character() {
        final CharacterDoc[] c = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                c[0] = (CharacterDoc) field(room, "character");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        return c[0];
    }

    private String said() {
        final String[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = room.joyBrushDrawing());
        return r[0];
    }

    private boolean until(java.util.concurrent.Callable<Boolean> c, long ms) throws Exception {
        long end = android.os.SystemClock.uptimeMillis() + ms;
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (c.call()) return true;
            Emu.sleep(300);
        }
        return c.call();
    }

    /** JoyBrush's stage for a 60 x 120 drawing with a head and hips pinned (AvatarExport's layout). */
    private static File stage(Context app) throws Exception {
        File dir = new File(app.getCacheDir(), "jb-avatar-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        Bitmap b = Bitmap.createBitmap(60, 120, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xff22cc66);
        new Canvas(b).drawRect(6, 6, 54, 114, p);
        try (FileOutputStream out = new FileOutputStream(new File(dir, "art.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        JSONArray pins = new JSONArray()
                .put(new JSONObject().put("role", "head").put("x", 0.5).put("y", 0.2))
                .put(new JSONObject().put("role", "hips").put("x", 0.5).put("y", 0.6));
        String puppet = new JSONObject().put("format", JoyBrushDoor.FORMAT).put("name", NAME).put("w", 60).put("h", 120)
                .put("pins", pins).toString();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "puppet.json"))) {
            out.write(puppet.getBytes(StandardCharsets.UTF_8));
        }
        return dir;
    }

    /** The Menu, then its "Back to the drawing" row (the sheet scrolls on a short screen). */
    private void tapBackInMenu(File out, String shot) throws Exception {
        final View menu = (View) field(room, "menuButton");
        Emu.tap(menu);
        Emu.sleep(1500);
        android.view.accessibility.AccessibilityNodeInfo row = Emu.find("Back to the drawing", 3000);
        for (int i = 0; row == null && i < 4; i++) {           // the row sits below the fold: swipe the sheet up
            android.util.DisplayMetrics m = room.getResources().getDisplayMetrics();
            Emu.drag(m.widthPixels / 2f, m.heightPixels * 0.85f, m.widthPixels / 2f, m.heightPixels * 0.45f, 300, 100);
            Emu.sleep(800);
            row = Emu.find("Back to the drawing", 1500);
        }
        assertNotNull("the Menu shows \"Back to the drawing\" for a character pinned in JoyBrush", row);
        Emu.save(Emu.screen(), new File(out, shot));
        Emu.tapText("Back to the drawing", 3000);
    }

    @Test
    public void aPinnedCharacterGoesBackToItsDrawing() throws Exception {
        final Context app = Emu.ins().getTargetContext();
        final File out = Emu.dir("backtodrawing");
        final StringBuilder log = new StringBuilder("back to the drawing\n");
        final String fault = Emu.fault();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            final String drawing = DrawingLibrary.create(app);
            assertNotNull("a JoyBrush drawing was made in its list", drawing);
            log.append("drawing ").append(drawing).append('\n');

            // JoyBrush's Open in Avatar Studio, as it arrives: the stage and the drawing's name
            Intent in = new Intent().setClassName(app.getPackageName(), "cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity")
                    .putExtra(JoyBrushAvatarImportActivity.EXTRA_STAGE, stage(app).getAbsolutePath())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (!"nodrawing".equals(fault)) in.putExtra(JoyBrushAvatarImportActivity.EXTRA_DRAWING, drawing);
            app.startActivity(in);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            assertTrue("the room opened on the JoyBrush character", until(() -> character() != null && NAME.equals(character().name), 30_000));
            Emu.sleep(2500);
            assertEquals("the character remembers its drawing", drawing, said());
            final String path = (String) field(room, "characterPath");
            assertNotNull("the character was saved in the folder", path);
            CharacterDoc onDisk = CharacterStore.read(app, path);
            assertEquals("and the folder file says so too", drawing, onDisk == null ? null : JoyBrushDoor.drawingOf(onDisk.json));
            log.append("character ").append(path).append('\n');

            // Back to the drawing: saved first, then that drawing asked for, on top of the JoyBrush screen under the room
            final AtomicReference<Intent> sent = new AtomicReference<>();
            AvatarRoomActivity.onBackToDrawing = sent::set;
            tapBackInMenu(out, "01_menu_back_row.png");
            assertTrue("the intent that opens the drawing was made", until(() -> sent.get() != null, 30_000));
            Intent go = sent.get();
            assertEquals(new ComponentName(app, "cc.joycreator.joybrush.android.JoyBrushActivity").getClassName(),
                    go.getComponent() == null ? null : go.getComponent().getClassName());
            assertEquals("it opens the very drawing", drawing, go.getStringExtra("joybrush_drawing_file"));
            assertTrue("it lands on the JoyBrush screen underneath, never a second one",
                    (go.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0 && (go.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0);
            log.append("back: ").append(go).append('\n');

            // a drawing gone from JoyBrush's list: says so, nothing opens
            assertNull("the drawing went to Trash (the reason when not)", DrawingLibrary.delete(app, drawing));
            sent.set(null);
            Emu.sleep(1500);
            tapBackInMenu(out, "02_menu_back_row_gone.png");
            assertTrue("it says the drawing is gone", Emu.find("That drawing is no longer in JoyBrush", 10_000) != null);
            Emu.save(Emu.screen(), new File(out, "03_gone_note.png"));
            Emu.sleep(1500);
            assertNull("and nothing opened", sent.get());
            log.append("gone: said so, nothing opened\n");
            Log.i(TAG, log.toString());
        } finally {
            AvatarRoomActivity.onBackToDrawing = null;
            Log.i(TAG, "back to the drawing\n" + log);
        }
    }
}
