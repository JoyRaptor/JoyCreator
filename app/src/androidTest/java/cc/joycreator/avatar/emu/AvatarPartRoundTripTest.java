package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.intake.PartJoyBrush;
import cc.joycreator.avatar.intake.PartReturnSwap;
import cc.joycreator.avatar.ui.RoomEdit;
import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * AVA-k, the whole round trip with the REAL JoyBrush (AvatarPartReturnTest plays JoyBrush's half; this one does not). The room's
 * Edit in JoyBrush opens JoyBrush on the part's drawing with the return asked for; JoyBrush shows its "Back to Avatar" row
 * (its Export menu reads the same request); a stroke is painted; JoyBrush's own Back to Avatar writes the page as a transparent PNG
 * and starts the room's return door; the room swaps the painting in as ONE undo step and leaves JoyBrush's stage folder gone.
 * One Undo brings the old drawing back (the old art stays reachable), and there is no second step.
 *
 * <p>Fail-first: the planted-fault branch drops the return request on the way out, so JoyBrush has nowhere to send it back.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarPartRoundTripTest {
    private static final String TAG = Emu.TAG;

    private AvatarRoomActivity room;

    private static Object field(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }

    private <T> T onMain(Callable<T> c) {
        final Object[] r = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                r[0] = c.call();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }

    private CharacterDoc character() {
        return onMain(() -> (CharacterDoc) field(room, "character"));
    }

    private String imgOf(String part) {
        return onMain(() -> PartReturnSwap.imgOf(((CharacterDoc) field(room, "character")).json, part));
    }

    private String undoName() {
        return onMain(() -> ((RoomEdit) field(room, "edit")).undoName());
    }

    private boolean undo() {
        Boolean b = onMain(() -> ((RoomEdit) field(room, "edit")).undo());
        return b != null && b;
    }

    private static boolean until(Callable<Boolean> c, long ms) throws Exception {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            if (Boolean.TRUE.equals(c.call())) return true;
            Emu.sleep(300);
        }
        return Boolean.TRUE.equals(c.call());
    }

    private static int stages(Context app) {
        File[] kids = app.getCacheDir().listFiles((d, n) -> n.startsWith("jb-part-return-"));
        return kids == null ? 0 : kids.length;
    }

    /** A finger stroke across the middle of JoyBrush's canvas (a real paint, so what comes back differs from what went out). */
    private static void stroke(View v) {
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        float x0 = at[0] + v.getWidth() * 0.3f, x1 = at[0] + v.getWidth() * 0.7f, y = at[1] + v.getHeight() * 0.5f;
        long down = SystemClock.uptimeMillis();
        android.app.Instrumentation ins = Emu.ins();
        ins.sendPointerSync(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x0, y, 0));
        for (int i = 1; i <= 20; i++) {
            float x = x0 + (x1 - x0) * i / 20f;
            ins.sendPointerSync(MotionEvent.obtain(down, down + i * 16L, MotionEvent.ACTION_MOVE, x, y + (i % 2) * 6f, 0));
        }
        ins.sendPointerSync(MotionEvent.obtain(down, down + 21 * 16L, MotionEvent.ACTION_UP, x1, y, 0));
    }

    @Test
    public void aPartGoesToTheRealJoyBrushAndBackAsOneUndoStep() throws Exception {
        final Context app = Emu.ins().getTargetContext();
        final File out = Emu.dir("partroundtrip");
        final StringBuilder log = new StringBuilder("part round trip\n");
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(2000);

            // two parts with a drawing each, and the character saved
            final String[] parts = new String[2];
            CharacterDoc doc = character();
            doc.walk((n, d, p) -> {
                String img = PartReturnSwap.imgOf(doc.json, n.id);
                if (img != null && !n.id.equals("root")) {
                    boolean fresh = parts[0] == null || (parts[1] == null && !img.equals(PartReturnSwap.imgOf(doc.json, parts[0])));
                    if (fresh) parts[parts[0] == null ? 0 : 1] = n.id;
                }
            });
            assertNotNull("the character has a part with a drawing", parts[0]);
            assertNotNull("and a second one", parts[1]);
            final String a = parts[0], b = parts[1];
            Emu.ins().runOnMainSync(() -> room.saveNow());
            assertTrue("the character was saved in the folder", until(() -> field(room, "characterPath") != null, 20_000));
            final String imgA = imgOf(a), imgB = imgOf(b);
            final byte[] oldBytes = PartReturnSwap.pictureBytes(character().json, imgA, PartJoyBrush.CODEC);
            assertNotNull("the part's old drawing reads", oldBytes);
            int stagesBefore = stages(app);
            log.append("part ").append(a).append(" (").append(imgA).append("), other ").append(b).append('\n');

            // OUT: the real JoyBrush opens on the part's drawing, asked to send it back
            Emu.ins().runOnMainSync(() -> room.editInJoyBrush(a));
            final JoyBrushActivity jb = Emu.resumed(JoyBrushActivity.class, 90_000);
            assertNotNull("JoyBrush opened", jb);
            final View canvas = (View) onMain(() -> field(jb, "canvas"));
            assertTrue("JoyBrush opened the part's drawing", until(() -> onMain(() -> call(canvas, "getBoardDocument")) != null, 60_000));
            Object ask = onMain(() -> call(jb, "getPartReturn"));
            assertNotNull("JoyBrush knows where the drawing goes back to (its Export menu shows Back to ...)", ask);
            assertEquals("the row says Back to Avatar", "Avatar", onMain(() -> call(ask, "getLabel")));
            log.append("JoyBrush open, return to ").append((String) onMain(() -> call(ask, "getLabel"))).append('\n');

            // paint, then JoyBrush's own Back to Avatar (the row's action)
            Emu.sleep(1500);
            stroke(canvas);
            Emu.sleep(2500);
            String refused = onMain(() -> {
                Object d = call(canvas, "getBoardDocument");
                Method m = null;
                for (Method k : jb.getClass().getDeclaredMethods()) if (k.getName().equals("startSendToPart")) m = k;
                if (m == null) throw new AssertionError("JoyBrush has no Back to (part) action");
                m.setAccessible(true);
                return (String) m.invoke(jb, d);
            });
            assertNull("Back to Avatar started (" + refused + ")", refused);

            // BACK: the room takes it in
            room = Emu.resumed(AvatarRoomActivity.class, 90_000);
            boolean swapped = until(() -> !imgA.equals(imgOf(a)), 60_000);
            assertTrue("the part's picture changed after Back to Avatar", swapped);
            String newImg = imgOf(a);
            assertEquals("the other part is untouched", imgB, imgOf(b));
            byte[] newBytes = PartReturnSwap.pictureBytes(character().json, newImg, PartJoyBrush.CODEC);
            assertNotNull("the new picture reads", newBytes);
            boolean painted = !java.util.Arrays.equals(oldBytes, newBytes);
            log.append("swapped ").append(imgA).append(" -> ").append(newImg).append(", bytes ").append(oldBytes.length)
                    .append(" -> ").append(newBytes.length).append(painted ? " (differ)" : " (same)").append('\n');
            assertTrue("JoyBrush's stage folder was deleted", until(() -> stages(app) <= stagesBefore, 30_000));
            assertFalse("JoyBrush is no longer on top", onMain(() -> jb.hasWindowFocus()));
            String step = undoName();
            assertNotNull("one undo step was made", step);
            log.append("step: ").append(step).append('\n');

            // the old art stays reachable: ONE undo brings it back, and that was the only step
            assertTrue("Undo works", undo());
            assertEquals("one Undo brings the old drawing back", imgA, imgOf(a));
            assertTrue("the old drawing is the same picture",
                    java.util.Arrays.equals(oldBytes, PartReturnSwap.pictureBytes(character().json, imgOf(a), PartJoyBrush.CODEC)));
            assertEquals(imgB, imgOf(b));
            assertNull("that was the only step", undoName());
            Log.i(TAG, "PROBE partroundtrip PASS " + log.toString().replace('\n', ' '));
        } finally {
            Log.i(TAG, log.toString());
            Activity top = Emu.resumed();
            if (top instanceof JoyBrushActivity) Emu.ins().runOnMainSync(top::finish);
        }
    }
}
