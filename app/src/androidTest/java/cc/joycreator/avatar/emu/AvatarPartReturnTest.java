package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.intake.PartJoyBrush;
import cc.joycreator.avatar.intake.PartReturnSwap;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * AVA-k, "Edit in JoyBrush" round trip, the Avatar half. A part is sent out (the intent that would open JoyBrush is read, not
 * followed: JoyBrush's own half is another branch), then JoyBrush's return is played exactly as it will arrive (a transparent
 * PNG alone in {@code <cache>/jb-part-return-<uuid>/part.png} and the token handed back unchanged) at the receiver activity, which
 * reopens the room. The part's picture must be the painted one, the other part untouched, JoyBrush's folder gone, and ONE Undo must
 * bring the old drawing back. A blank return must change nothing.
 *
 * <p>Planted faults ({@code -e fault <name>}, the test must then FAIL): {@code blank} returns an empty picture where a painting is
 * expected; {@code wrongpart} hands back the other part's token where this part's change is expected.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarPartReturnTest {
    private static final String TAG = Emu.TAG;

    private AvatarRoomActivity room;

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private CharacterDoc character() throws Exception {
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

    private String imgOf(String part) throws Exception {
        final String[] r = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                r[0] = PartReturnSwap.imgOf(((CharacterDoc) field(room, "character")).json, part);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        return r[0];
    }

    private String undoName() throws Exception {
        final String[] r = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                r[0] = ((RoomEdit) field(room, "edit")).undoName();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        return r[0];
    }

    private boolean undo() {
        final boolean[] r = {false};
        Emu.ins().runOnMainSync(() -> {
            try {
                r[0] = ((RoomEdit) field(room, "edit")).undo();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        return r[0];
    }

    /** A transparent picture of this size with one coloured disc in it (or nothing in it: a blank return). */
    private static File stage(Context app, int w, int h, boolean empty) throws Exception {
        File dir = new File(app.getCacheDir(), "jb-part-return-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        if (!empty) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xff22cc66);
            new Canvas(b).drawCircle(w / 2f, h / 2f, Math.min(w, h) / 3f, p);
        }
        File png = new File(dir, "part.png");
        try (FileOutputStream out = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        return png;
    }

    private static byte[] bytes(File f) throws Exception {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    /** JoyBrush's return, as it will arrive. */
    private static void comeBack(Context app, File png, String token) {
        app.startActivity(new Intent().setClassName(app.getPackageName(), PartReturnSwap.RECEIVER)
                .putExtra(PartReturnSwap.EXTRA_PNG, png.getAbsolutePath())
                .putExtra(PartReturnSwap.EXTRA_TOKEN, token)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private boolean until(java.util.concurrent.Callable<Boolean> c, long ms) throws Exception {
        long end = android.os.SystemClock.uptimeMillis() + ms;
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (c.call()) return true;
            Emu.sleep(300);
        }
        return c.call();
    }

    @Test
    public void aPartGoesOutAndComesBackAsOneUndoStep() throws Exception {
        final Context app = Emu.ins().getTargetContext();
        final File out = Emu.dir("partreturn");
        final StringBuilder log = new StringBuilder("part return\n");
        final String fault = Emu.fault();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(2000);

            // two parts with a drawing each (the first two the character has), and the character saved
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
            final String path = (String) field(room, "characterPath");
            final String imgA = imgOf(a), imgB = imgOf(b);
            final int[] sizeA = PartReturnSwap.workingSize(character().json, imgA, PartJoyBrush.CODEC);
            assertNotNull(sizeA);
            log.append("parts ").append(a).append(" (").append(imgA).append(") and ").append(b).append("; ").append(path).append('\n');

            // OUT: the part's own drawing, with the return asked for
            final AtomicReference<Intent> sent = new AtomicReference<>();
            PartJoyBrush.onOpen = sent::set;
            try {
                Emu.ins().runOnMainSync(() -> room.editInJoyBrush(a));
                assertTrue("the intent that opens JoyBrush was made", until(() -> sent.get() != null, 60_000));
            } finally {
                PartJoyBrush.onOpen = null;
            }
            Intent go = sent.get();
            assertEquals(PartReturnSwap.RECEIVER, go.getStringExtra(PartReturnSwap.EXTRA_RECEIVER));
            assertEquals("Avatar", go.getStringExtra(PartReturnSwap.EXTRA_LABEL));
            PartReturnSwap.Token tk = PartReturnSwap.parse(go.getStringExtra(PartReturnSwap.EXTRA_TOKEN));
            assertNotNull("the token reads back", tk);
            assertEquals(a, tk.part);
            assertEquals(imgA, tk.img);
            assertEquals(path, tk.character);
            String token = go.getStringExtra(PartReturnSwap.EXTRA_TOKEN);
            if ("wrongpart".equals(fault)) token = PartReturnSwap.token(path, b, imgB);   // planted: the wrong part's token comes back

            // first, a blank return: it must change nothing (the room reopens on the saved character and says why)
            File empty = stage(app, sizeA[0], sizeA[1], true);
            File emptyDir = empty.getParentFile();
            comeBack(app, empty, go.getStringExtra(PartReturnSwap.EXTRA_TOKEN));
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            assertTrue("JoyBrush's folder was deleted", until(() -> !emptyDir.exists(), 30_000));
            Emu.sleep(4000);
            assertEquals("a blank return leaves the part as it was", imgA, imgOf(a));
            assertEquals("and makes no step", null, undoName());
            // BACK: a painting twice as fine, the same shape
            File png = stage(app, sizeA[0] * 2, sizeA[1] * 2, "blank".equals(fault));    // (planted "blank": an empty one)
            byte[] sent1 = bytes(png);
            File stageDir = png.getParentFile();
            comeBack(app, png, token);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            final String changedFrom = imgA;
            boolean swapped = until(() -> !changedFrom.equals(imgOf(a)), 30_000);
            assertTrue("the part's picture changed after the return", swapped);
            assertEquals("the other part is untouched", imgB, imgOf(b));
            assertFalse("JoyBrush's folder was deleted", stageDir.exists());
            String newImg = imgOf(a);
            byte[] now = PartReturnSwap.pictureBytes(character().json, newImg, PartJoyBrush.CODEC);
            assertTrue("the painted picture is the one the part shows", java.util.Arrays.equals(sent1, now));
            JSONObject fine = character().json.optJSONObject("fine");
            assertNotNull("the part still takes up its size", fine == null ? null : fine.optJSONArray(newImg));
            assertEquals(sizeA[0], fine.optJSONArray(newImg).optInt(0));
            assertEquals(sizeA[1], fine.optJSONArray(newImg).optInt(1));
            String step = undoName();
            assertNotNull("one undo step was made", step);
            log.append("swapped: ").append(imgA).append(" -> ").append(newImg).append(", step: ").append(step).append('\n');

            // ONE undo brings the old drawing back, and there is no second step
            assertTrue("Undo works", undo());
            assertEquals("one Undo brings the old drawing back", imgA, imgOf(a));
            assertEquals(imgB, imgOf(b));
            assertEquals("that was the only step", null, undoName());
            assertFalse("a second Undo has nothing to take back", undo());

            Log.i(TAG, log.toString());
        } finally {
            PartJoyBrush.onOpen = null;
            Log.i(TAG, "part return\n" + log);
        }
    }
}
