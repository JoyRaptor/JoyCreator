package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;
import cc.joycreator.avatar.file.PinName;
import cc.joycreator.avatar.ui.StageView;

/**
 * NAME-2b: a pin is named from the row of its part's pins. The picture then says the name, naming is one Undo, nothing on the
 * character moves, and an empty name brings the number (or the body's word) back.
 */
@RunWith(AndroidJUnit4.class)
public final class AvatarPinNamesTest {
    private AvatarRoomActivity room;
    private File out;
    private int shots;
    private final List<String> wrong = new ArrayList<>();

    @Test
    public void aPinIsNamed() throws Exception {
        out = Emu.dir("pinnames");
        Emu.turn();
        Emu.ins().getTargetContext().startActivity(new Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(12_000);
            TextView[] tabs = (TextView[]) field(room, "stageTabs");

            // a drawing with two pins dropped on it
            ui(() -> tabs[1].performClick());
            Emu.sleep(1500);
            String face = part("face");
            ui(() -> room.reshape(true));
            Emu.sleep(1200);
            double[] b = new double[4];
            ui(() -> System.arraycopy(room.bounds(face), 0, b, 0, 4));
            double cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2;
            ui(() -> room.drop(face, cx, cy));
            ui(() -> room.drop(face, cx + (b[2] - b[0]) / 5, cy + (b[3] - b[1]) / 5));
            Emu.sleep(1200);
            JSONArray pins = json(face).getJSONObject("mesh").getJSONArray("pins");
            int last = pins.length() - 1;
            String number = String.valueOf(last + 1);
            show("Pin names");
            shot("numbers");
            check("a new pin has a number", dots().contains(number), dots().toString());

            name(number, "Cheek");
            shot("named");
            check("the picture says the name", dots().contains("Cheek"), dots().toString());
            check("a hovering pen is told", "Cheek pin: drag to pose".equals(hover("Cheek")), hover("Cheek"));
            undo();
            check("one Undo takes it back", dots().contains(number) && !dots().contains("Cheek")
                    && json(face).getJSONObject("mesh").getJSONArray("pins").length() == last + 1, dots().toString());

            show("Pin names");
            name(number, "Cheek");
            name("Cheek", "");
            check("an empty name brings the number back", dots().contains(number), dots().toString());
            ui(() -> room.reshape(false));

            // a limb's own words
            ui(() -> tabs[0].performClick());
            Emu.sleep(1500);
            String arm = part("armL");
            check("the arm is a limb", LimbOps.isLimb(json(arm)), "no");
            show("Pin names");
            shot("arm");
            name("Hand", "Paw");
            shot("arm-named");
            check("the arm's pin says it", dots().contains("Paw") && dots().contains("Elbow"), dots().toString());
            undo();
            check("one Undo brings Hand back", dots().contains("Hand"), dots().toString());
        } finally {
            if (room != null) ui(() -> room.finish());
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** The chip called {@code now} is tapped and the answer typed. */
    private void name(String now, String to) throws Exception {
        View[] chip = {null};
        ui(() -> chip[0] = chip((View) get("parts"), now));
        if (chip[0] == null) {
            check("a chip called " + now, false, "none");
            return;
        }
        ui(() -> {
            View v = chip[0];
            while (v != null && !v.performClick()) v = v.getParent() instanceof View ? (View) v.getParent() : null;
        });
        Emu.sleep(900);
        AccessibilityNodeInfo box = null;
        for (int i = 0; i < 20 && box == null; i++) {
            box = box(Emu.ins().getUiAutomation().getRootInActiveWindow());
            Emu.sleep(200);
        }
        if (box == null) {
            check("a box to type in", false, "none");
            return;
        }
        Bundle a = new Bundle();
        a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, to);
        box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
        Emu.sleep(400);
        shot("asking-" + (to.isEmpty() ? "none" : to));
        Emu.clickText("=" + room.getString(android.R.string.ok), 5000);
        Emu.sleep(1000);
    }

    private static AccessibilityNodeInfo box(AccessibilityNodeInfo n) {
        if (n == null || "android.widget.EditText".contentEquals(String.valueOf(n.getClassName()))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo b = box(n.getChild(i));
            if (b != null) return b;
        }
        return null;
    }

    /** The chip with these words that sits under "Pin names" (a limb's pins are also buttons elsewhere on the card). */
    private View chip(View root, String text) {
        List<TextView> all = new ArrayList<>();
        words(root, all);
        boolean after = false;
        for (TextView t : all) {
            String s = t.getText().toString();
            if (room.getString(R.string.avatar_pin_names).equalsIgnoreCase(s)) after = true;
            else if (after && text.equals(s)) return t;
        }
        return null;
    }

    private static void words(View v, List<TextView> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) out.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) words(((ViewGroup) v).getChildAt(i), out);
    }

    private void show(String title) throws Exception {
        boolean[] ok = {false};
        ui(() -> {
            List<TextView> all = new ArrayList<>();
            words((View) get("parts"), all);
            for (TextView t : all) {
                if (!title.equalsIgnoreCase(t.getText().toString())) continue;
                View p = t;
                while (p != null && !(p instanceof ScrollView)) p = p.getParent() instanceof View ? (View) p.getParent() : null;
                if (p == null) return;
                int[] a = new int[2], b = new int[2];
                t.getLocationOnScreen(a);
                p.getLocationOnScreen(b);
                p.scrollBy(0, a[1] - b[1] - 20);
                ok[0] = true;
            }
        });
        check(title + " is on the card", ok[0], "not there");
        Emu.sleep(600);
    }

    private List<String> dots() throws Exception {
        List<String> l = new ArrayList<>();
        ui(() -> {
            StageView.LandmarkLayer m = (StageView.LandmarkLayer) get(((String) get("inHand")) != null && room.reshaping() ? "reshapeLayer" : "pins");
            for (StageView.Dot d : m.dots()) if (d.label != null) l.add(d.label);
        });
        return l;
    }

    private String hover(String name) {
        return cc.joycreator.avatar.ui.StageHoverLabels.forDot(null, 0, name);
    }

    private JSONObject json(String id) throws Exception {
        JSONObject[] j = {null};
        ui(() -> j[0] = ((CharacterDoc) get("character")).find(id).json);
        return j[0];
    }

    private String part(String role) throws Exception {
        String[] id = {null};
        ui(() -> ((CharacterDoc) get("character")).walk((n, d, p) -> {
            if (id[0] == null && role.equals(n.role)) id[0] = n.id;
        }));
        ui(() -> {
            if (id[0].equals(get("inHand"))) room.inHand(id[0]);          // (a second tap puts it away)
            room.inHand(id[0]);
        });
        Emu.sleep(1200);
        return id[0];
    }

    private void undo() {
        ui(() -> {
            try {
                Object e = field(room, "edit");
                e.getClass().getMethod("undo").invoke(e);
            } catch (Exception x) {
                throw new RuntimeException(x);
            }
        });
        Emu.sleep(1000);
    }

    private void shot(String name) throws Exception {
        Bitmap s = Emu.screen();
        Emu.save(s, new File(out, String.format(java.util.Locale.US, "%02d-%s.png", ++shots, name)));
        s.recycle();
    }

    private void check(String what, boolean ok, String got) {
        android.util.Log.i(Emu.TAG, (ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": " + got));
        if (!ok) wrong.add(what + ": " + got);
    }

    private static void ui(Runnable r) {
        Throwable[] t = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                r.run();
            } catch (Throwable x) {
                t[0] = x;
            }
        });
        if (t[0] != null) throw new RuntimeException(t[0]);
    }

    private Object get(String name) {
        try {
            return field(room, name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
