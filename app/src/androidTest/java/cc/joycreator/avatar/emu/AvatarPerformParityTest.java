package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

import static org.junit.Assert.assertTrue;

/**
 * Parity audit items 30-33 (lane C, 12-05): Perform as the pilot's (PILOT_06-perform, PILOT_07-perform-lower) on Topps.
 * <ul>
 *   <li>30: the Perform pill lights pink (Studio.LIVE, the shared palette) and the part header (name, Parts | Layers) is gone.</li>
 *   <li>31: the record button is the ring; the take bar stays where it is while the controls scroll under it.</li>
 *   <li>32: the joystick starts put away even where the old "stick" memory was left on (as on the audit's phone), and Blink is a
 *       chip in the Buttons row, not a big button beside Hold to talk.</li>
 *   <li>33: the habits are lit chips (no tick boxes), and a tap on one is one undo step.</li>
 * </ul>
 * Every failure is collected and reported together. Pictures for the draft pairs: pictures/perform-parity/1-top.png (scrolled to
 * the top, as PILOT_06) and 2-lower.png (scrolled to the end, as PILOT_07); notes in checks.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarPerformParityTest {
    private final StringBuilder log = new StringBuilder();
    private final List<String> failed = new ArrayList<>();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void performLooksAsThePilots() throws Exception {
        out = Emu.dir("perform-parity");
        Context app = Emu.ins().getTargetContext();
        // the audit's phone had the joystick left on under the old memory: plant that before the room opens
        app.getSharedPreferences("avatar_room", Context.MODE_PRIVATE).edit().putBoolean("stick", true).commit();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (the sprite sheet is kept in the Joy folder)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(6000);
            ui(() -> call("selectStage", 3));
            Emu.sleep(2500);

            // 30: pink Perform, no part header
            ui(() -> {
                TextView[] tabs = (TextView[]) get("stageTabs");
                Object fill = tabs[3].getTag(R.id.avatar_anim_fill);
                check("Perform pill is the palette pink", fill instanceof Integer && (Integer) fill == Studio.LIVE, "fill " + hex(fill));
                Object header = get("panelHeaderOrNull");
                View pathName = (View) get("pathName");
                View head = header instanceof View ? (View) header : (View) pathName.getParent();
                check("part header hidden in Perform", !shownOnScreen(head), "header shown: " + shownOnScreen(head));
            });

            // 31: ring record button; the take bar pinned
            View panel = (View) get("performPanel");
            ScrollView[] sc = {null};
            View[] recb = {null};
            ui(() -> {
                recb[0] = byHover(panel, room.getString(R.string.avatar_hover_record));
                check("record button found", recb[0] != null, "");
                if (recb[0] != null) {
                    float dp = room.getResources().getDisplayMetrics().density;
                    check("record button is the ring", recb[0].getClass().getSimpleName().equals("RecordRing"), recb[0].getClass().getSimpleName());
                    check("ring is 44 dp", Math.abs(recb[0].getWidth() - 44 * dp) < 2, "w " + recb[0].getWidth() / dp + " dp");
                }
                sc[0] = firstScroll(panel);
            });
            int[] before = new int[2], after = new int[2];
            if (recb[0] != null && sc[0] != null) {
                ui(() -> recb[0].getLocationOnScreen(before));
                ui(() -> sc[0].scrollTo(0, 100000));
                Emu.sleep(800);
                ui(() -> recb[0].getLocationOnScreen(after));
                check("take bar stays put while the controls scroll", before[1] == after[1] && recb[0].isShown(), "y " + before[1] + " -> " + after[1]);
                ui(() -> sc[0].scrollTo(0, 0));
                Emu.sleep(600);
            } else check("scrolling controls found", false, "scroll " + sc[0]);
            shot("1-top");

            // 32: joystick put away; Blink is a Buttons chip
            ui(() -> {
                check("joystick starts put away", fieldOf(panel, "stickPad") == null, "stick pad shown");
                TextView blink = byText(panel, room.getString(R.string.avatar_blink));
                check("Blink found", blink != null, "");
                if (blink != null) {
                    float dp = room.getResources().getDisplayMetrics().density;
                    check("Blink is a chip in a chip row", blink.getParent().getClass().getSimpleName().equals("ChipWrap"), blink.getParent().getClass().getSimpleName());
                    check("Blink is chip height, not a big button", blink.getHeight() <= 34 * dp, "h " + blink.getHeight() / dp + " dp");
                }
            });

            // 33: habits as lit chips; a tap is one undo step
            boolean[] breathesWas = {true};
            ui(() -> {
                check("no tick boxes left in Perform", countText(panel, "check") == 0, countText(panel, "check") + " ticks");
                TextView breathes = byText(panel, room.getString(R.string.avatar_breathes));
                check("Breathes found", breathes != null, "");
                if (breathes != null)
                    check("Breathes is a chip", breathes.getParent().getClass().getSimpleName().equals("ChipWrap"), breathes.getParent().getClass().getSimpleName());
                breathesWas[0] = breathe();
                if (breathes != null) breathes.performClick();
            });
            Emu.sleep(600);
            ui(() -> check("tapping Breathes switches it", breathe() != breathesWas[0], "still " + breathesWas[0]));
            ui(() -> ((View) get("undoButton")).performClick());          // the room's own Undo, as a finger would
            Emu.sleep(600);
            ui(() -> check("one undo puts it back", breathe() == breathesWas[0], "now " + breathe()));

            ui(() -> {
                ScrollView s = firstScroll(panel);
                if (s != null) s.scrollTo(0, 100000);
            });
            Emu.sleep(800);
            shot("2-lower");

            // 33: the panel ends with Use it: Export and Sprite sheet; the sheet bakes into the Joy folder
            ui(() -> {
                check("Use it row", byText(panel, room.getString(R.string.avatar_use_it)) != null, "no Use it");
                check("Use it: Export", byHover(panel, room.getString(R.string.avatar_hover_use_export)) != null, "no Export");
                check("Use it: Sprite sheet", byHover(panel, room.getString(R.string.avatar_hover_use_sprite_sheet)) != null, "no Sprite sheet");
            });
            bakeSheet();
        } finally {
            app.getSharedPreferences("avatar_room", Context.MODE_PRIVATE).edit().remove("stick").commit();
            Log.i(Emu.TAG, "perform parity:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "checks.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        assertTrue("Perform differs from the pilot: " + failed, failed.isEmpty());
    }

    /** Saves the character and bakes it as the Sprite sheet chip does; the sheet is copied into the pictures to be looked at. */
    private void bakeSheet() throws Exception {
        ui(() -> call("saveQuietly"));
        String rel = null;
        for (int i = 0; i < 40 && rel == null; i++) {
            Emu.sleep(250);
            rel = (String) get("characterPath");
        }
        check("character saved for the bake", rel != null, "no path");
        if (rel == null) return;
        final String ref = rel;
        final Object[] got = {null, null};
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        ui(() -> cc.joycreator.avatar.perform.TakeSheet.bake(room, ref, "Topps", null, (pic, plan) -> {
            got[0] = pic;
            got[1] = plan;
            done.countDown();
        }));
        done.await(90, java.util.concurrent.TimeUnit.SECONDS);
        check("sprite sheet baked and saved", got[0] != null, "pic " + got[0]);
        if (got[0] == null) return;
        cc.joycreator.avatar.perform.TakeSheet.Plan plan = (cc.joycreator.avatar.perform.TakeSheet.Plan) got[1];
        log.append("sheet ").append(got[0]).append(": ").append(plan.n).append(" frames at ").append(plan.fps).append(", ")
                .append(plan.cols()).append('x').append(plan.rows()).append('\n');
        check("idle sheet is the pilot's 2.5 s at 12 a second", plan.n == 30 && plan.fps == 12 && plan.cols() == 6 && plan.rows() == 5, plan.n + "@" + plan.fps);
        byte[] png = com.fadcam.joyfolder.android.JoyFolderHome.open(room).readAll((String) got[0]);
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length);
        check("sheet is cols x rows cells of 256", b != null && b.getWidth() == 6 * 256 && b.getHeight() == 5 * 256, b == null ? "unreadable" : b.getWidth() + "x" + b.getHeight());
        if (b != null) {
            check("sheet's corner is see-through", (b.getPixel(0, 0) >>> 24) == 0, Integer.toHexString(b.getPixel(0, 0)));
            Emu.save(b, new File(out, "3-sheet.png"));
            b.recycle();
        }
    }

    private boolean breathe() {
        CharacterDoc d = (CharacterDoc) get("character");
        JSONObject st = d == null ? null : d.json.optJSONObject("settings");
        return st == null || !st.has("breathe") || st.optBoolean("breathe", true);
    }

    private void check(String what, boolean ok, String detail) {
        log.append(ok ? "ok   " : "FAIL ").append(what).append(ok ? "" : " (" + detail + ")").append('\n');
        if (!ok) failed.add(what);
    }

    private static boolean shownOnScreen(View v) {
        return v != null && v.isShown() && v.getHeight() > 0;
    }

    private static String hex(Object o) {
        return o instanceof Integer ? Integer.toHexString((Integer) o) : String.valueOf(o);
    }

    private static View byHover(View v, String desc) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (desc.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = byHover(((ViewGroup) v).getChildAt(i), desc);
            if (f != null) return f;
        }
        return null;
    }

    private static TextView byText(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            TextView f = byText(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    private static int countText(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return 0;
        int n = v instanceof TextView && text.contentEquals(((TextView) v).getText()) ? 1 : 0;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += countText(((ViewGroup) v).getChildAt(i), text);
        return n;
    }

    private static ScrollView firstScroll(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            ScrollView f = firstScroll(((ViewGroup) v).getChildAt(i));
            if (f != null) return f;
        }
        return null;
    }

    private void shot(String name) throws Exception {
        for (String w : new String[]{"Wait", "Close app"}) {                       // an emulator "isn't responding" box over the room
            try {
                if (Emu.find(w, 300) != null) {
                    Emu.clickText(w, 1000);
                    Emu.sleep(800);
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        Bitmap s = Emu.screen();
        log.append("picture ").append(name).append(s == null ? " (none)" : "").append('\n');
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private void call(String method, Object... args) {
        try {
            for (java.lang.reflect.Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            log.append("no method ").append(method).append('\n');
        } catch (Exception e) {
            log.append(method).append(" threw ").append(e.getCause() != null ? e.getCause() : e).append('\n');
        }
    }

    private static Object fieldOf(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** A field of the room; "...OrNull" names a field that may not exist on older code (null then). */
    private Object get(String name) {
        boolean optional = name.endsWith("OrNull");
        String n = optional ? name.substring(0, name.length() - 6) : name;
        try {
            Field f = AvatarRoomActivity.class.getDeclaredField(n);
            f.setAccessible(true);
            return f.get(room);
        } catch (NoSuchFieldException e) {
            if (optional) return null;
            throw new RuntimeException(e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
