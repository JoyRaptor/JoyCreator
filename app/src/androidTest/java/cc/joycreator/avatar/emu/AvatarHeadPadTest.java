package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.ui.HeadPad;
import cc.joycreator.avatar.ui.SolverStage;

/**
 * AVA-g2, the owner's second half (12-29): "Both his head I picture and also on the left controller underneath": the
 * head pad under the picture, in Perform, turned Topps's body as well as his head. A real finger on the pad goes to each
 * side and corner and stays; all the while the body's drawing, a leg and the tail must stay as they stand at rest
 * (their turn, their place, which way round they are), and the character must not walk off or flip. On built-in Topps
 * and on a copy with hand edits.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarHeadPadTest {

    private static final String[][] PARTS = {{"n7fso9", "the body"}, {"n7lvme", "the left leg"}, {"n7k74g", "the tail"}};

    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private AvatarRoomActivity room;
    private Inputs inputs;
    private SolverStage gl;
    private TextView[] tabs;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    private void note(String what) {
        log.append("      ").append(what).append('\n');
        Log.i(Emu.TAG, what);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private static Field fieldOf(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private Object roomField(String name) throws Exception {
        return fieldOf(AvatarRoomActivity.class, name).get(room);
    }

    private static String f(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    private static HeadPad padIn(View v) {
        if (v instanceof HeadPad && v.isShown()) return (HeadPad) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                HeadPad p = padIn(g.getChildAt(i));
                if (p != null) return p;
            }
        }
        return null;
    }

    /** The range a part's turn (degrees), place and handedness kept over a while. */
    private static final class Range {
        double a0 = 1e9, a1 = -1e9, x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
        boolean left, right;

        void add(double[] m) {
            if (m == null) return;
            double a = Math.toDegrees(Math.atan2(m[1], m[0]));
            if (m[0] * m[3] - m[1] * m[2] < 0) { left = true; a = Math.toDegrees(Math.atan2(-m[1], -m[0])); } else right = true;
            a0 = Math.min(a0, a); a1 = Math.max(a1, a);
            x0 = Math.min(x0, m[4]); x1 = Math.max(x1, m[4]);
            y0 = Math.min(y0, m[5]); y1 = Math.max(y1, m[5]);
        }

        String say() {
            return "turn " + f(a0) + ".." + f(a1) + ", at " + f(x0) + ".." + f(x1) + ", " + f(y0) + ".." + f(y1) + (left ? (right ? ", BOTH ways round" : ", mirrored") : "");
        }
    }

    private Range[] watch(long ms, Runnable each) {
        Range[] r = new Range[PARTS.length];
        for (int i = 0; i < r.length; i++) r[i] = new Range();
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(40);
            if (each != null) each.run();
            for (int i = 0; i < r.length; i++) r[i].add(gl.matrix(PARTS[i][0]));
        }
        return r;
    }

    private void character(String who, Runnable open) throws Exception {
        ui(open);
        Emu.sleep(4000);
        Emu.tap(tabs[3]);
        Emu.sleep(3000);
        HeadPad[] found = {null};
        ui(() -> found[0] = padIn(room.getWindow().getDecorView()));
        HeadPad pad = found[0];
        check(pad != null, who + ": the head pad is on the Perform panel");
        if (pad == null) return;
        int[] at = new int[2];
        pad.getLocationOnScreen(at);
        float cx = at[0] + pad.getWidth() / 2f, cy = at[1] + pad.getHeight() / 2f, rx = pad.getWidth() * 0.44f, ry = pad.getHeight() * 0.44f;

        Walker w = (Walker) roomField("walker");
        double wx0 = w == null ? 0 : w.x, wy0 = w == null ? 0 : w.y;
        boolean flip0 = inputs.flip();
        Range[] rest = watch(4000, null);
        for (int i = 0; i < PARTS.length; i++) note(who + " at rest, " + PARTS[i][1] + ": " + rest[i].say());
        Emu.save(Emu.screen(), new File(out, who + "-0-rest.png"));

        String[] names = {"left", "right", "up", "down", "up-left", "down-right"};
        float[][] to = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, 1}};
        for (int k = 0; k < to.length; k++) {
            final float bx = cx + to[k][0] * rx, by = cy + to[k][1] * ry;
            long t0 = SystemClock.uptimeMillis();
            Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, cx, cy);
            for (int i = 1; i <= 20; i++) {
                SystemClock.sleep(20);
                Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, cx + (bx - cx) * i / 20f, cy + (by - cy) * i / 20f);
            }
            Range[] held = watch(2500, () -> Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, bx, by));
            double tx = fieldOf(Inputs.class, "turnX").getDouble(inputs), ty = fieldOf(Inputs.class, "turnY").getDouble(inputs);
            w = (Walker) roomField("walker");
            double wx = w == null ? 0 : w.x, wy = w == null ? 0 : w.y;
            boolean wh = w != null && w.held, fl = inputs.flip();
            Emu.save(Emu.screen(), new File(out, who + "-" + (k + 1) + "-pad-" + names[k] + ".png"));
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, bx, by);
            Range[] after = watch(1500, null);

            note(who + " pad " + names[k] + ": head turn " + f(tx * 100) + "%, " + f(ty * 100) + "%; walked to " + f(wx) + ", " + f(wy) + " (was " + f(wx0) + ", " + f(wy0)
                    + "); body held " + wh + "; flipped " + fl + " (was " + flip0 + ")");
            check(Math.abs(tx - to[k][0]) < 0.35 && Math.abs(ty - to[k][1]) < 0.35, who + " pad " + names[k] + ": the head goes where the pad says");
            check(!wh && Math.abs(wx - wx0) < 3 && Math.abs(wy - wy0) < 3 && fl == flip0, who + " pad " + names[k] + ": the character does not walk, drop or flip");
            for (int i = 0; i < PARTS.length; i++) {
                for (int pass = 0; pass < 2; pass++) {
                    Range h = pass == 0 ? held[i] : after[i], r = rest[i];
                    String when = pass == 0 ? "" : " after letting go";
                    double da = Math.max(r.a0 - h.a0, h.a1 - r.a1), dx = Math.max(r.x0 - h.x0, h.x1 - r.x1), dy = Math.max(r.y0 - h.y0, h.y1 - r.y1);
                    boolean ok = da < 2 && dx < 4 && dy < 4 && h.left == r.left && h.right == r.right;
                    if (!ok || pass == 0) note(who + " pad " + names[k] + when + ", " + PARTS[i][1] + ": " + h.say());
                    check(ok, who + " pad " + names[k] + when + ": " + PARTS[i][1] + " stays as it stood (turn +" + f(Math.max(0, da)) + " degrees, moved " + f(Math.max(0, dx)) + ", " + f(Math.max(0, dy)) + ")");
                }
            }
        }
    }

    @Test
    public void theHeadPadTurnsTheHeadAlone() throws Exception {
        out = Emu.dir("head-pad");
        Context app = Emu.ins().getTargetContext();
        String edited = null;
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            // the copy with hand edits: the head turns about another point and further, the body sways more with the stick
            CharacterDoc d = CharacterAssets.load(app, CharacterAssets.TOPPS);
            JSONObject j = new JSONObject(d.json.toString());
            j.put("name", "TEST pad edited");
            edit(j.optJSONObject("root"));
            edited = CharacterStore.save(app, CharacterOpen.read(j.toString()), null);
            check(edited != null, "the hand-edited copy is saved");

            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);
            inputs = (Inputs) roomField("inputs");
            gl = (SolverStage) roomField("glStage");
            tabs = (TextView[]) roomField("stageTabs");

            character("Topps", () -> room.openBuiltIn(CharacterAssets.TOPPS));

            CharacterStore.Entry entry = null;
            for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.path.equals(edited)) entry = e;
            check(entry != null, "the hand-edited copy is on the room's shelf");
            if (entry != null) {
                final CharacterStore.Entry e = entry;
                character("Edited", () -> room.openFromFolder(e));
            }
        } finally {
            if (room != null) {
                ui(() -> room.openBuiltIn(CharacterAssets.TOPPS));
                Emu.sleep(1500);
            }
            if (edited != null) CharacterStore.remove(app, edited);          // the TEST copy goes to the folder's trash
            if (room != null) ui(() -> room.finish());
            java.nio.file.Files.write(new File(out, "log.txt").toPath(), log.toString().getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(log.toString(), 0, fails);
    }

    private static void edit(JSONObject n) throws Exception {
        if (n == null) return;
        if ("head".equals(n.optString("role"))) {
            JSONObject p = n.optJSONObject("pivot");
            if (p != null) p.put("y", p.optDouble("y") + 6);
            org.json.JSONArray links = n.optJSONArray("links");
            for (int i = 0; links != null && i < links.length(); i++)
                if ("turnX".equals(links.optJSONObject(i).optString("sig"))) links.optJSONObject(i).put("amt", 8);
        }
        org.json.JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) edit(kids.optJSONObject(i));
    }
}
