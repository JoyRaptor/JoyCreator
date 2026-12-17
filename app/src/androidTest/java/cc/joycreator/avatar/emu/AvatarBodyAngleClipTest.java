package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.BodyViews;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;

/**
 * Two device looks the emulator proves first.
 *
 * <p><b>AVA-d</b>, Add another angle by picture on the body card: built-in Topps, a real tap on "Give the body its own angles", then
 * the "Add another angle by picture" chips show (his own way, Left, left out); a real tap on Front opens the phone's picture picker
 * (a picture of it, then Back); a picture is put in as that chooser would (the room's own door, in one undo step): Front gets its own
 * drawing and its chip goes; one Undo takes it away again.</p>
 *
 * <p><b>AVA-l</b>, clipping layers from a layered file: a small Photoshop file made here (Skin a round, Blush clipped to it, Loose on
 * top, not clipped) goes in through the room's own layered-file door; Blush is cut to the round, Loose is left alone.</p>
 *
 * <p>Safe on a phone with real work: only characters named TEST (or the import's new, unnamed one) that did not exist before the
 * test are made, and they go to the folder's Trash at the end. Pictures: files/avatar-emu/body-clip/*.png.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarBodyAngleClipTest {
    static final String BODY_NAME = "TEST AVA-d Topps";
    static final String LABEL = "Add another angle by picture";
    static final String CLIP_NAME = "TEST AVA-l clip";
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private AvatarRoomActivity room;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void bodyAngleByPictureAndClippingLayers() throws Exception {
        File out = Emu.dir("body-clip");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        Set<String> before = characterPaths(app);
        boolean bodyDone = false, clipDone = false;
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            closeFirstRunDoor();
            try {
                bodyDone = bodyAngle(app, out);
            } catch (Throwable t) {
                check(false, "AVA-d stopped: " + t);
            }
            try {
                clipDone = clipping(app, out);
            } catch (Throwable t) {
                check(false, "AVA-l stopped: " + t);
            }
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            Emu.sleep(3000);
            trashTestWork(app, before);
            check(bodyDone, "AVA-d ran to its end");
            check(clipDone, "AVA-l ran to its end");
            Log.i(Emu.TAG, "body angle + clip:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "body-clip.txt"))) {
                w.write(log.toString());
            }
            org.junit.Assert.assertEquals("body angle + clip (see the AvatarEmu log):\n" + log, 0, fails);
        }
    }

    // ── AVA-d ──
    private boolean bodyAngle(Context app, File out) throws Exception {
        Emu.ins().runOnMainSync(() -> {
            room.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS);
        });
        Emu.sleep(3000);
        rename(BODY_NAME);                                                    // first, so anything saved is a TEST copy
        Emu.sleep(3500);                                                     // (its autosave rebuilds the card: wait it out)
        Emu.ins().runOnMainSync(() -> call("selectStage", 0));
        Emu.sleep(1500);
        // AVA-d2: "Its own turn drawings" is one of the pilot's seldom-used sections, folded until its title is tapped (AVA-q3,
        // CardFolds.RARE); a person opens it with a tap on the title, and so does this test
        View fold = onMain(() -> byText(root(), "Its own turn drawings"));
        check(fold != null, "the body card has the section Its own turn drawings");
        if (fold == null) return false;
        boolean shut = onMain(() -> !cc.joycreator.avatar.ui.CardFolds.isOpen((TextView) fold));
        log.append("(Its own turn drawings starts ").append(shut ? "folded" : "open").append(")\n");
        if (shut) {
            Emu.ins().runOnMainSync(() -> scrollTo(fold));
            Emu.sleep(600);
            tapInRoom(() -> byText(root(), "Its own turn drawings"), out, "open-fold");
            Emu.sleep(900);
        }
        View give = onMain(() -> byText(root(), "Give the body its own angles"));
        check(give != null, "the body card offers Give the body its own angles");
        if (give == null) return false;
        Emu.ins().runOnMainSync(() -> scrollTo(give));
        Emu.sleep(700);
        shot(out, "0-body-card");
        boolean shows = onMain(() -> middleShows(clickable(give)));
        check(shows, "Give the body its own angles is on the screen to tap");
        if (!shows) return false;
        tapInRoom(() -> byText(root(), "Give the body its own angles"), out, "give");
        Emu.sleep(2000);
        View label = onMain(() -> byText(root(), "Add another angle by picture"));
        check(label != null, "after it: Add another angle by picture shows");
        if (label == null) {
            shot(out, "fail-no-add-label");
            return false;
        }
        Emu.ins().runOnMainSync(() -> scrollTo(label));
        Emu.sleep(600);
        List<String> chips = onMain(() -> chipsAfter(byText(root(), LABEL)));
        shot(out, "1-add-angle-chips");
        check(chips.contains("Front") && chips.contains("Right side") && chips.contains("Left three-quarter") && chips.contains("Right three-quarter"),
                "its chips: " + chips);
        check(!chips.contains("Left side"), "Left, the way Topps is drawn, is left out (it has its drawing)");
        View front = onMain(() -> chipView(byText(root(), LABEL), "Front"));
        check(front != null, "the Front chip is there to tap");
        if (front == null) return false;
        Emu.ins().runOnMainSync(() -> scrollTo(front));
        Emu.sleep(500);
        tapInRoom(() -> chipView(byText(root(), LABEL), "Front"), out, "front");
        Emu.sleep(3500);
        shot(out, "2-picture-picker");
        Object[] asked = new Object[2];
        Emu.ins().runOnMainSync(() -> {
            asked[0] = fieldOr(room, "bodyFor");
            asked[1] = fieldOr(room, "bodyView");
        });
        check(asked[0] != null && "front".equals(asked[1]), "the tap asks the phone for a picture for Front (" + asked[1] + ")");
        AvatarRoomActivity back = null;                                      // Back out of the picker (a Back first goes up its folders): nothing changes
        for (int i = 0; i < 5 && back == null; i++) {
            Emu.shell("input keyevent 4");
            Emu.sleep(1500);
            try {
                back = Emu.resumed(AvatarRoomActivity.class, 2_500);
            } catch (Throwable notYet) {
                back = null;
            }
        }
        check(back != null, "Back leaves the picker for the room");
        if (back == null) return false;
        room = back;
        boolean stillNone = onMain(() -> {
            CharacterDoc.Node t = cc.joycreator.avatar.ui.BodyPins.torso(character());
            return t != null && !BodyViews.hasDrawingAt(t.json, "front");
        });
        check(stillNone, "Back from the picker: nothing was added");
        File pic = frontPicture(app);
        Emu.ins().runOnMainSync(() -> call("bodyDoor", Uri.fromFile(pic)));     // the picture the chooser would hand back
        Emu.sleep(3500);
        boolean[] got = {false};
        Emu.ins().runOnMainSync(() -> {
            CharacterDoc.Node t = cc.joycreator.avatar.ui.BodyPins.torso(character());
            got[0] = t != null && BodyViews.hasDrawingAt(t.json, "front");
        });
        check(got[0], "the picture is put in as the body's Front angle");
        View label2 = onMain(() -> byText(root(), "Add another angle by picture"));
        if (label2 != null) Emu.ins().runOnMainSync(() -> scrollTo(label2));
        Emu.sleep(600);
        List<String> chips2 = onMain(() -> chipsAfter(byText(root(), LABEL)));
        shot(out, "3-front-added");
        check(label2 != null && !chips2.contains("Front") && chips2.contains("Right side"), "its chip goes; the others stay (" + chips2 + ")");
        boolean undone = onMain(() -> {
            try {
                return ((cc.joycreator.avatar.ui.RoomEdit) field(room, "edit")).undo();
            } catch (Exception e) {
                return false;
            }
        });
        Emu.sleep(1500);
        boolean gone = onMain(() -> {
            CharacterDoc.Node t = cc.joycreator.avatar.ui.BodyPins.torso(character());
            return t != null && !BodyViews.hasDrawingAt(t.json, "front");
        });
        check(undone && gone, "one Undo takes the Front angle away again");
        return true;
    }

    // ── AVA-l ──
    private boolean clipping(Context app, File out) throws Exception {
        File psd = new File(app.getCacheDir(), "ava-l-clip.psd");
        try (FileOutputStream f = new FileOutputStream(psd)) {
            f.write(clipPsd());
        }
        CharacterDoc before = character();
        Emu.ins().runOnMainSync(() -> call("layeredDoor", Uri.fromFile(psd)));
        Emu.sleep(1200);
        for (int i = 0; i < 30 && character() == before; i++) Emu.sleep(500);   // (a slow phone reads the file longer: rename only the character it made)
        if (character() == before) log.append("(the layered file had not come in after 16 s)\n");
        shot(out, "4-layered-file-in");                                      // (the toast says how many layers, and that one was clipped)
        rename(CLIP_NAME);
        Emu.sleep(2500);
        shot(out, "5-clipped-layer-on-stage");
        Object[] r = new Object[4];
        Emu.ins().runOnMainSync(() -> {
            CharacterDoc d = character();
            r[0] = d == null ? null : d.name;
            r[1] = alphaAt(d, "Blush", 6, 40);           // over nothing: cut away
            r[2] = alphaAt(d, "Blush", 120, 40);         // over the round: kept
            r[3] = alphaAt(d, "Loose", 4, 4);            // not clipped: kept even over nothing
        });
        check(CLIP_NAME.equals(r[0]), "the layered file came in as a character (" + r[0] + ")");
        check(Integer.valueOf(0).equals(r[1]), "Blush, clipped to Skin, is cut away where Skin is empty (alpha " + r[1] + ")");
        check(Integer.valueOf(255).equals(r[2]), "...and kept where Skin has paint (alpha " + r[2] + ")");
        check(Integer.valueOf(255).equals(r[3]), "Loose, not clipped, is left alone (alpha " + r[3] + ")");
        return true;
    }

    /** A 240 px file, bottom to top: Skin (a round in the middle), Blush (a band across, clipped to Skin), Loose (a square, not clipped). */
    static byte[] clipPsd() throws Exception {
        List<Lay> order = new ArrayList<>();
        Lay skin = layer("Skin", 0, 0, 240, 240, 240, 200, 160);
        for (int y = 0; y < 240; y++)
            for (int x = 0; x < 240; x++) if ((x - 120) * (x - 120) + (y - 120) * (y - 120) > 70 * 70) skin.rgba[(y * 240 + x) * 4 + 3] = 0;
        order.add(skin);
        Lay blush = layer("Blush", 80, 0, 240, 80, 230, 60, 140);
        blush.clip = 1;
        order.add(blush);
        order.add(layer("Loose", 0, 0, 40, 40, 60, 120, 230));
        return psd(order, 240, 240);
    }

    /** The alpha of one layer's own picture at (x, y) in that layer, or null. */
    private static Integer alphaAt(CharacterDoc d, String name, int x, int y) {
        if (d == null) return null;
        JSONObject n = named(d.json.optJSONObject("root"), name);
        JSONObject pics = d.json.optJSONObject("pictures");
        String u = n == null || pics == null ? null : pics.optString(n.optString("img"), null);
        int comma = u == null ? -1 : u.indexOf(',');
        if (comma < 0) return null;
        byte[] raw = android.util.Base64.decode(u.substring(comma + 1), android.util.Base64.DEFAULT);
        Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (b == null || x >= b.getWidth() || y >= b.getHeight()) return null;
        int a = Color.alpha(b.getPixel(x, y));
        b.recycle();
        return a;
    }

    private static JSONObject named(JSONObject n, String name) {
        if (n == null) return null;
        if (name.equals(n.optString("name"))) return n;
        JSONArray ks = n.optJSONArray("kids");
        if (ks != null) for (int i = 0; i < ks.length(); i++) {
            JSONObject f = named(ks.optJSONObject(i), name);
            if (f != null) return f;
        }
        return null;
    }

    /** A front view of a body: a plain green rounded shape, as a picture file. */
    private static File frontPicture(Context app) throws Exception {
        Bitmap b = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF4CC38A);
        c.drawOval(30, 20, 270, 390, p);
        p.setColor(0xFFF2C14E);
        c.drawOval(90, 120, 210, 330, p);
        File f = new File(app.getCacheDir(), "ava-d-front.png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
        return f;
    }

    // ── the TEST work goes to the Trash ──
    private static Set<String> characterPaths(Context app) {
        Set<String> s = new HashSet<>();
        try {
            for (CharacterStore.Entry e : com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> CharacterStore.list(app)).get()) s.add(e.path);
        } catch (Exception e) {
            Log.w(Emu.TAG, "characters not listed", e);
        }
        return s;
    }

    /** Characters that were not there before the test and carry a TEST name (or the import's own new name) go to the Trash. */
    private void trashTestWork(Context app, Set<String> before) throws Exception {
        String untitled = app.getString(com.fadcam.R.string.avatar_untitled);
        int[] gone = {0};
        List<String> left = new ArrayList<>();
        com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> {
            for (CharacterStore.Entry e : CharacterStore.list(app)) {
                if (before.contains(e.path)) continue;
                CharacterDoc d = CharacterStore.read(app, e.path);
                String nm = d == null ? e.name : d.name;
                if (nm == null || !(nm.startsWith("TEST ") || nm.equals(untitled))) continue;
                if (CharacterStore.remove(app, e.path)) gone[0]++;
                else left.add(nm);
            }
            return null;
        }).get();
        check(gone[0] >= 1 && left.isEmpty(), "the TEST characters are put in the folder's Trash (" + gone[0] + (left.isEmpty() ? "" : ", left " + left) + ")");
    }

    // ── a Photoshop file, as tools/jvm-harness/PsdReaderTest writes one (raw channels) ──
    static class Lay {
        String name;
        int top, left, w, h, clip;
        int[] rgba;
    }

    static Lay layer(String name, int top, int left, int w, int h, int r, int g, int b) {
        Lay l = new Lay();
        l.name = name;
        l.top = top;
        l.left = left;
        l.w = w;
        l.h = h;
        l.rgba = new int[w * h * 4];
        for (int i = 0; i < w * h; i++) {
            l.rgba[i * 4] = r;
            l.rgba[i * 4 + 1] = g;
            l.rgba[i * 4 + 2] = b;
            l.rgba[i * 4 + 3] = 255;
        }
        return l;
    }

    static byte[] psd(List<Lay> fileOrder, int width, int height) throws Exception {
        ByteArrayOutputStream info = new ByteArrayOutputStream();
        DataOutputStream di = new DataOutputStream(info);
        di.writeShort(fileOrder.size());
        List<byte[]> data = new ArrayList<>();
        int[] ids = {0, 1, 2, -1};
        for (Lay l : fileOrder) {
            di.writeInt(l.top);
            di.writeInt(l.left);
            di.writeInt(l.top + l.h);
            di.writeInt(l.left + l.w);
            di.writeShort(4);
            for (int c = 0; c < 4; c++) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                DataOutputStream d = new DataOutputStream(o);
                d.writeShort(0);
                for (int i = 0; i < l.w * l.h; i++) d.writeByte(l.rgba[i * 4 + c]);
                byte[] ch = o.toByteArray();
                data.add(ch);
                di.writeShort(ids[c]);
                di.writeInt(ch.length);
            }
            di.writeBytes("8BIM");
            di.writeBytes("norm");
            di.writeByte(255);
            di.writeByte(l.clip);
            di.writeByte(0);
            di.writeByte(0);
            ByteArrayOutputStream ex = new ByteArrayOutputStream();
            DataOutputStream de = new DataOutputStream(ex);
            de.writeInt(0);   // no mask
            de.writeInt(0);   // blending ranges
            byte[] nm = l.name.getBytes("ISO-8859-1");
            de.writeByte(nm.length);
            de.write(nm);
            int pad = (nm.length + 1) % 4;
            if (pad != 0) de.write(new byte[4 - pad]);
            byte[] exb = ex.toByteArray();
            di.writeInt(exb.length);
            di.write(exb);
        }
        for (byte[] c : data) di.write(c);
        byte[] infoB = info.toByteArray();
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(f);
        d.writeBytes("8BPS");
        d.writeShort(1);
        d.write(new byte[6]);
        d.writeShort(4);
        d.writeInt(height);
        d.writeInt(width);
        d.writeShort(8);
        d.writeShort(3);
        d.writeInt(0);
        d.writeInt(0);
        d.writeInt(4 + infoB.length);
        d.writeInt(infoB.length);
        d.write(infoB);
        return f.toByteArray();
    }

    // ── helpers ──
    /** A real tap, once the room's window has focus again (a system dialog on a test phone or emulator can take it): says what had it. */
    private void tapInRoom(Get<View> find, File out, String step) throws Exception {
        for (int i = 0; i < 3; i++) {
            boolean focused = onMain(() -> room.hasWindowFocus());
            if (focused) break;
            StringBuilder f = new StringBuilder();
            for (String l : Emu.shell("dumpsys window").split("\n")) if (l.contains("mCurrentFocus") || l.contains("mFocusedApp")) f.append(l.trim()).append(' ');
            log.append("(before ").append(step).append(": the room had no focus: ").append(f).append(")\n");
            shot(out, "focus-" + step + "-" + i);
            Emu.shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS");
            Emu.sleep(1500);
        }
        // found afresh and measured in one go on the main thread: the card rebuilds (an autosave, a scroll), and a view found
        // before that is no longer on the screen, so a tap at its old place lands on nothing
        float[] at = onMain(() -> {
            View v = find.get();
            if (v == null) return null;
            View c = clickable(v);
            if (!middleShows(c)) scrollTo(c);
            int[] xy = new int[2];
            c.getLocationOnScreen(xy);
            return c.isAttachedToWindow() && c.isShown() ? new float[]{xy[0] + c.getWidth() / 2f, xy[1] + c.getHeight() / 2f} : null;
        });
        check(at != null, step + ": the button is on the screen to tap");
        if (at == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1], 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, at[0], at[1], 0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        Emu.ins().getUiAutomation().injectInputEvent(down, true);
        Emu.ins().getUiAutomation().injectInputEvent(up, true);
        down.recycle();
        up.recycle();
        log.append("(").append(step).append(": tapped at ").append((int) at[0]).append(',').append((int) at[1]).append(")\n");
    }

    private void closeFirstRunDoor() {
        Emu.ins().runOnMainSync(() -> {                                     // (a fresh install's first-run door lies over the panel: closed as its X does)
            View door = room.getWindow().getDecorView().findViewWithTag(cc.joycreator.avatar.ui.FirstRunDoor.LAYER_TAG);
            if (door != null) try {
                Method m = cc.joycreator.avatar.ui.FirstRunDoor.class.getDeclaredMethod("close", View.class);
                m.setAccessible(true);
                m.invoke(null, door);
                log.append("(the first-run door was showing: closed)\n");
            } catch (Exception e) {
                log.append("(first-run door not closed: ").append(e).append(")\n");
            }
        });
        Emu.sleep(800);
    }

    private void rename(String name) {
        Emu.ins().runOnMainSync(() -> {
            try {
                ((cc.joycreator.avatar.ui.RoomEdit) field(room, "edit")).apply("Rename the character", d -> {
                    d.json.put("name", name);
                    JSONObject r = d.json.optJSONObject("root");
                    if (r != null) r.put("name", name);
                });
            } catch (Exception e) {
                log.append("rename: ").append(e).append('\n');
            }
        });
    }

    private CharacterDoc character() {
        return (CharacterDoc) fieldOr(room, "character");
    }

    private View root() {
        return room.getWindow().getDecorView();
    }

    private static View byText(View v, String text) {
        if (v.isShown() && v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = byText(((ViewGroup) v).getChildAt(i), text);
                if (f != null) return f;
            }
        return null;
    }

    private static void texts(View v, List<String> into) {
        if (v instanceof TextView && ((TextView) v).getText().length() > 0) into.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), into);
    }

    /** The row of chips that follows a label in its column. */
    private static View rowAfter(View label) {
        ViewGroup col = (ViewGroup) label.getParent();
        int i = col.indexOfChild(label);
        return i + 1 < col.getChildCount() ? col.getChildAt(i + 1) : null;
    }

    private static List<String> chipsAfter(View label) {
        List<String> t = new ArrayList<>();
        if (label == null || !(label.getParent() instanceof ViewGroup)) return t;
        View row = rowAfter(label);
        if (row != null) texts(row, t);
        return t;
    }

    private static View chipView(View label, String text) {
        if (label == null || !(label.getParent() instanceof ViewGroup)) return null;
        View row = rowAfter(label);
        View t = row == null ? null : byText(row, text);
        return t == null ? null : clickable(t);
    }

    private static View clickable(View v) {
        View c = v;
        while (c != null && !c.isClickable() && c.getParent() instanceof View) c = (View) c.getParent();
        return c == null ? v : c;
    }

    /** Brings a view onto the screen as a finger scrolling every panel around it would (a short panel on a folded phone hides the card's foot). */
    private static void scrollTo(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent())
            if (p instanceof android.widget.ScrollView || p instanceof androidx.core.widget.NestedScrollView) {
                android.graphics.Rect r = new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight());
                ((ViewGroup) p).offsetDescendantRectToMyCoords(v, r);
                ((View) p).scrollTo(0, Math.max(0, r.top - Math.max(0, (((View) p).getHeight() - v.getHeight()) / 2)));
                break;
            }
        v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true);
    }

    /** Whether the middle of a view is on the screen and not cut off by a panel around it. */
    private static boolean middleShows(View v) {
        android.graphics.Rect r = new android.graphics.Rect();
        if (!v.getGlobalVisibleRect(r)) return false;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return r.contains(at[0] + v.getWidth() / 2, at[1] + v.getHeight() / 2);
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

    private void call(String method, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            throw new NoSuchMethodException(method);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object fieldOr(Object o, String name) {
        try {
            return field(o, name);
        } catch (Exception e) {
            return null;
        }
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
