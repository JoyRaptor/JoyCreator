package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity;

/**
 * AVA-v: a drawing sent from JoyBrush to Avatar a second time updates the character made from it the first time. JoyBrush's own
 * hand-off is played twice (a stage folder in the cache, art.png + puppet.json, and the drawing's file named as JoyBrush names it, given
 * to the room's receiver): the first send makes the character; it is then changed in the room (a pin moved, breathing on); the second send
 * of the same drawing, now painted blue, must change that same character's picture and nothing else: no second character, the
 * moved pin and the setting kept. One Undo gives the old picture back; "Make a new one instead" leaves the first character as it
 * was and makes a second from the blue drawing.
 *
 * <p>Safe on a phone with real work: only characters named TEST that did not exist before are made, and they go to the folder's
 * Trash at the end. Pictures: files/avatar-emu/resend/*.png.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarJoyBrushResendTest {
    static final String NAME = "TEST AVA-v puppet";
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private AvatarRoomActivity room;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void aSecondSendUpdatesTheCharacterMadeFromThatDrawing() throws Exception {
        File out = Emu.dir("resend");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        Set<String> before = characterPaths(app);
        String source = "TEST ava-v " + UUID.randomUUID().toString().substring(0, 8) + ".joybrush";   // the drawing's file in JoyBrush's list
        boolean finished = false;
        try {
            // 1: the first send makes the character
            send(app, source, 0xFF3CB371);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Object[] a = state();
            check(NAME.equals(a[0]), "the first send makes the character (" + a[0] + ")");
            check(near((Integer) a[3], 0xFF3CB371), "...with the green drawing");
            String uid = (String) a[1], path = (String) a[2];
            check(uid != null && path != null, "it is saved in the folder (" + path + ")");
            if (uid == null || path == null) return;

            // 2: worked on in the room: a pin moved, breathing on (one step), and saved
            boolean[] changed = {false};
            Emu.ins().runOnMainSync(() -> {
                try {
                    changed[0] = ((cc.joycreator.avatar.ui.RoomEdit) field(room, "edit")).apply("Move a pin", d -> {
                        JSONObject pin = firstPin(d.json);
                        pin.put("x", pin.getDouble("x") + 7);
                        d.json.getJSONObject("settings").put("breathe", true);
                    });
                } catch (Exception e) {
                    log.append("edit: ").append(e).append('\n');
                }
            });
            check(changed[0], "a pin moved and breathing turned on in the room");
            saveNow();
            Object[] b = state();
            double pinX = (Double) b[4];

            // 3: the same drawing, painted blue, sent again
            send(app, source, 0xFF3060E0);
            Emu.sleep(6000);
            room = Emu.resumed(AvatarRoomActivity.class, 30_000);
            Emu.sleep(2000);
            shot(out, "1-second-send");
            Object[] c = state();
            int made = newTestCharacters(app, before).size();
            check(made == 1, "still one character from that drawing, not a second (" + made + " made)");
            check(uid.equals(c[1]), "the room holds the same character (" + c[1] + ")");
            check(near((Integer) c[3], 0xFF3060E0), "...now with the blue drawing");
            check(c[4] != null && Math.abs((Double) c[4] - pinX) < 0.01, "...the moved pin kept (" + c[4] + " vs " + pinX + ")");
            check(Boolean.TRUE.equals(c[5]), "...breathing kept on");

            // 4: one Undo: the old picture back, the room's own work still there
            boolean undone = onMain(() -> {
                try {
                    return ((cc.joycreator.avatar.ui.RoomEdit) field(room, "edit")).undo();
                } catch (Exception e) {
                    return false;
                }
            });
            Emu.sleep(1000);
            Object[] d = state();
            check(undone && near((Integer) d[3], 0xFF3CB371), "one Undo: the green drawing again");
            check(d[4] != null && Math.abs((Double) d[4] - pinX) < 0.01 && Boolean.TRUE.equals(d[5]), "...with the moved pin and breathing");

            // 5: sent again, then "Make a new one instead": the first stays as it was, a second is made from the blue drawing
            send(app, source, 0xFF3060E0);
            Emu.sleep(6000);
            room = Emu.resumed(AvatarRoomActivity.class, 30_000);
            Emu.sleep(1500);
            boolean asked = onMain(() -> {
                try {
                    Method m = AvatarRoomActivity.class.getDeclaredMethod("drawingAsNew");
                    m.setAccessible(true);
                    m.invoke(room);
                    return true;
                } catch (Exception e) {
                    log.append("drawingAsNew: ").append(e).append('\n');
                    return false;
                }
            });
            check(asked, "the room offers Make a new one instead");
            Emu.sleep(2000);
            Object[] e = state();
            // (the new character opens off the main thread: up to 20 s for the room to hold it on a slow emulator, the same check after)
            for (int i = 0; i < 36 && (e[1] == null || uid.equals(e[1])); i++) {
                Emu.sleep(500);
                e = state();
            }
            Emu.sleep(1000);
            e = state();
            shot(out, "2-made-new-instead");
            List<String> fresh = newTestCharacters(app, before);
            check(fresh.size() == 2, "Make a new one instead: a second character (" + fresh.size() + ")");
            check(e[1] != null && !uid.equals(e[1]) && near((Integer) e[3], 0xFF3060E0), "...the room holds the new one, blue (" + e[1] + ")");
            CharacterDoc first = onIo(() -> CharacterStore.read(app, path));
            check(first != null && near(artColour(first), 0xFF3CB371), "...the first is left green, as it was");
            finished = true;
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            Emu.sleep(3000);
            trash(app, before);
            if (!finished) check(false, "the test ran to its end");
            Log.i(Emu.TAG, "resend:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "resend.txt"))) {
                w.write(log.toString());
            }
            org.junit.Assert.assertEquals("resend (see the AvatarEmu log):\n" + log, 0, fails);
        }
    }

    /** JoyBrush's hand-off, as AvatarExport stages it: art.png and puppet.json in a jb-avatar- folder of the cache. */
    private static void send(Context app, String source, int colour) throws Exception {
        File stage = new File(app.getCacheDir(), "jb-avatar-" + UUID.randomUUID());
        if (!stage.mkdirs()) throw new AssertionError("no stage folder");
        Bitmap b = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        cv.drawOval(40, 20, 260, 390, p);
        try (FileOutputStream o = new FileOutputStream(new File(stage, "art.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
        JSONArray pins = new JSONArray()
                .put(new JSONObject().put("role", "head").put("x", 0.5).put("y", 0.15))
                .put(new JSONObject().put("role", "hips").put("x", 0.5).put("y", 0.6))
                .put(new JSONObject().put("role", "footL").put("x", 0.4).put("y", 0.95))
                .put(new JSONObject().put("role", "footR").put("x", 0.6).put("y", 0.95));
        JSONObject puppet = new JSONObject().put("format", "joybrush.puppet/1").put("name", NAME).put("w", 300).put("h", 400)
                .put("pins", pins);
        try (FileOutputStream o = new FileOutputStream(new File(stage, "puppet.json"))) {
            o.write(puppet.toString().getBytes("UTF-8"));
        }
        Intent send = new Intent().setClassName(app.getPackageName(), JoyBrushAvatarImportActivity.class.getName())
                .putExtra(JoyBrushAvatarImportActivity.EXTRA_STAGE, stage.getAbsolutePath())
                .putExtra("joybrush_avatar_drawing", source);   // (JoyBrushAvatarImportActivity.EXTRA_DRAWING)
        // as JoyBrush does: started from the screen in front, in its task. (A NEW_TASK start from the app only brings the first
        // send's task forward again, and the receiver never runs.)
        android.app.Activity front = Emu.resumed();
        if (front == null) app.startActivity(send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        else Emu.ins().runOnMainSync(() -> front.startActivity(send));
    }

    /** name, uid, path, the drawing's colour in its middle, the first pin's x, breathing. */
    private Object[] state() {
        Object[] r = new Object[6];
        Emu.ins().runOnMainSync(() -> {
            try {
                CharacterDoc d = (CharacterDoc) field(room, "character");
                if (d == null) return;
                r[0] = d.name;
                r[1] = d.json.optString("uid", null);
                r[2] = (String) field(room, "characterPath");
                r[3] = artColour(d);
                JSONObject pin = firstPin(d.json);
                r[4] = pin == null ? null : pin.optDouble("x");
                JSONObject st = d.json.optJSONObject("settings");
                r[5] = st != null && st.optBoolean("breathe");
            } catch (Exception e) {
                log.append("state: ").append(e).append('\n');
            }
        });
        return r;
    }

    /** The drawing's own node (or, in a set of looks, its resting look). */
    private static JSONObject art(JSONObject doc) {
        JSONObject top = doc.optJSONObject("root").optJSONArray("kids").optJSONObject(0);
        if ("set".equals(top.optString("type"))) {
            String rest = top.optJSONObject("pick") == null ? null : top.optJSONObject("pick").optString("rest");
            JSONArray ks = top.optJSONArray("kids");
            for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i).optString("id").equals(rest)) return ks.optJSONObject(i);
            return ks == null ? null : ks.optJSONObject(0);
        }
        return top;
    }

    private static JSONObject firstPin(JSONObject doc) {
        JSONObject a = art(doc);
        JSONObject mesh = a == null ? null : a.optJSONObject("mesh");
        JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
        return pins == null || pins.length() == 0 ? null : pins.optJSONObject(0);
    }

    private static Integer artColour(CharacterDoc d) {
        JSONObject a = art(d.json);
        String u = a == null ? null : d.json.optJSONObject("pictures").optString(a.optString("img"), null);
        int comma = u == null ? -1 : u.indexOf(',');
        if (comma < 0) return null;
        byte[] raw = android.util.Base64.decode(u.substring(comma + 1), android.util.Base64.DEFAULT);
        Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (b == null) return null;
        int c = b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
        b.recycle();
        return c;
    }

    private static boolean near(Integer c, int want) {
        return c != null && Math.abs(Color.red(c) - Color.red(want)) < 30 && Math.abs(Color.green(c) - Color.green(want)) < 30
                && Math.abs(Color.blue(c) - Color.blue(want)) < 30;
    }

    private void saveNow() {
        boolean[] done = {false};
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = AvatarRoomActivity.class.getDeclaredMethod("saveCurrent", java.util.function.Consumer.class);
                m.setAccessible(true);
                m.invoke(room, (java.util.function.Consumer<String>) rel -> done[0] = true);
            } catch (Exception e) {
                log.append("save: ").append(e).append('\n');
            }
        });
        for (int i = 0; i < 40 && !done[0]; i++) Emu.sleep(250);
        check(done[0], "the room's work is saved");
    }

    // ── the TEST work goes to the Trash ──
    private static Set<String> characterPaths(Context app) {
        Set<String> s = new HashSet<>();
        try {
            for (CharacterStore.Entry e : onIo(() -> CharacterStore.list(app))) s.add(e.path);
        } catch (Exception e) {
            Log.w(Emu.TAG, "characters not listed", e);
        }
        return s;
    }

    private static List<String> newTestCharacters(Context app, Set<String> before) throws Exception {
        return onIo(() -> {
            List<String> out = new ArrayList<>();
            for (CharacterStore.Entry e : CharacterStore.list(app)) {
                if (before.contains(e.path)) continue;
                CharacterDoc d = CharacterStore.read(app, e.path);
                if (d != null && d.name != null && d.name.startsWith("TEST ")) out.add(e.path);
            }
            return out;
        });
    }

    private void trash(Context app, Set<String> before) {
        try {
            List<String> mine = newTestCharacters(app, before);
            int gone = 0;
            for (String p : mine) if (onIo(() -> CharacterStore.remove(app, p))) gone++;
            check(gone == mine.size(), "the TEST characters are put in the folder's Trash (" + gone + " of " + mine.size() + ")");
        } catch (Exception e) {
            check(false, "the TEST characters are put in the folder's Trash (" + e + ")");
        }
    }

    // ── helpers ──
    private static <T> T onIo(java.util.concurrent.Callable<T> c) throws Exception {
        return com.fadcam.joyfolder.android.JoyFolderHome.io().submit(c).get();
    }

    private interface Get<T> {
        T get();
    }

    private static <T> T onMain(Get<T> g) {
        Object[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }

    private static void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
