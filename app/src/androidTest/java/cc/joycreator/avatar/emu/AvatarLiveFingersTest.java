package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.ui.SolverStage;
import cc.joycreator.avatar.ui.StageView;

/**
 * The owner's note of 12-27 (AVA-g1..g5), with real fingers on the stage: "in perform I grab his head ... and instead his whole
 * body comes and his head doesn't rotate"; "when I move his head his body changes its rotation"; "in the motion ... I can't move
 * his head or his paws around"; "tops is not showing in the character preview". Built-in Topps, then a copy with hand edits
 * (walking switched off, the head renamed): a finger on the head turns the head and leaves the body alone, a finger on a paw takes
 * the paw, in Perform and in Motion; Set up is left as it was. Pictures: files/avatar-emu/live-fingers.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLiveFingersTest {
    private static final String TORSO = "n7fso9";                 // Topps's body drawing
    private static final float HEAD_X = 250, HEAD_Y = 185;        // the middle of Topps's face, the character's own pixels

    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private AvatarRoomActivity room;
    private Inputs inputs;
    private SolverStage gl;
    private StageView stage;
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

    private double num(String name) throws Exception {
        return fieldOf(Inputs.class, name).getDouble(inputs);
    }

    private Walker walker() throws Exception {
        return (Walker) roomField("walker");
    }

    /** A place on the stage (the character's own pixels) as a place on the screen. */
    private float[] screen(double cx, double cy) {
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        return new float[]{(float) (at[0] + stage.viewX() + cx * stage.viewScale()), (float) (at[1] + stage.viewY() + cy * stage.viewScale())};
    }

    private double torsoAngle() {
        double[] m = gl.matrix(TORSO);
        return m == null ? Double.NaN : Math.toDegrees(Math.atan2(m[1], m[0]));
    }

    /** What was true while the finger was still down. */
    private static final class Held {
        double turnX, turnY, lean, torso, wx, wy;
        boolean body;
        double[] hand, foot, tipL, tipFL;
    }

    /** A finger down at a stage place, dragged by (dx, dy) of the character's pixels, kept there; read; lifted. */
    private Held drag(double cx, double cy, double dx, double dy, long holdMs, String shot) throws Exception {
        float[] a = screen(cx, cy), b = screen(cx + dx, cy + dy);
        long t0 = SystemClock.uptimeMillis();
        Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, a[0], a[1]);
        for (int i = 1; i <= 30; i++) {
            SystemClock.sleep(20);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, a[0] + (b[0] - a[0]) * i / 30f, a[1] + (b[1] - a[1]) * i / 30f);
        }
        long end = SystemClock.uptimeMillis() + holdMs;
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(50);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, b[0], b[1]);
        }
        Held h = new Held();
        h.turnX = num("turnX");
        h.turnY = num("turnY");
        h.lean = num("leanX");
        h.torso = torsoAngle();
        Walker w = walker();
        h.body = w != null && w.held;
        h.wx = w == null ? 0 : w.x;
        h.wy = w == null ? 0 : w.y;
        h.hand = inputs.placed("handL");
        h.foot = inputs.placed("footL");
        Map<String, double[]> tips = gl.tips();
        h.tipL = tips.get("L") == null ? null : tips.get("L").clone();
        h.tipFL = tips.get("FL") == null ? null : tips.get("FL").clone();
        if (shot != null) Emu.save(Emu.screen(), new File(out, shot + ".png"));
        Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, b[0], b[1]);
        Emu.sleep(600);
        return h;
    }

    /**
     * A place on the character that is its body alone: outside the head, and further from every hand and foot than a finger
     * reaches (36 dp on the screen; a character drawn small is mostly within reach of a paw). Null when there is none.
     */
    private double[] bodySpot() throws Exception {
        float[] all, head;
        try {
            all = (float[]) SolverStage.class.getMethod("bodyBox").invoke(gl);
            head = (float[]) SolverStage.class.getMethod("headBox").invoke(gl);
        } catch (NoSuchMethodException e) {
            return null;                                                  // (the build before the fix)
        }
        if (all == null) return null;
        double reach = 36 * room.getResources().getDisplayMetrics().density / stage.viewScale() + 6;
        Map<String, double[]> tips = gl.tips();
        double[] best = null;
        double bd = 0;
        for (double y = all[1] + 14; y <= all[3] - 14; y += 6) {          // (well inside: breathing moves the outline a little)
            for (double x = all[0] + 14; x <= all[2] - 14; x += 6) {
                if (head != null && x >= head[0] - 4 && x <= head[2] + 4 && y >= head[1] - 4 && y <= head[3] + 4) continue;
                double near = 1e9;
                for (String k : new String[]{"L", "R", "FL", "FR"}) if (tips.get(k) != null) near = Math.min(near, Math.hypot(tips.get(k)[0] - x, tips.get(k)[1] - y));
                if (near > reach && near > bd && x + 55 <= all[2]) {
                    bd = near;
                    best = new double[]{x, y};
                }
            }
        }
        return best;
    }

    private void goTo(int stageTab) {
        Emu.tap(tabs[stageTab]);
        Emu.sleep(2500);
    }

    private static String f(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    /** Every check on one character. {@code open} opens it afresh (hands home, head forward, standing where it started). */
    private void character(String who, Runnable open, boolean walks) throws Exception {
        // ── Perform: the head ──
        ui(open);
        Emu.sleep(4000);
        goTo(3);
        Walker w = walker();
        double x0 = w == null ? 0 : w.x, y0 = w == null ? 0 : w.y, torso0 = torsoAngle();
        Emu.save(Emu.screen(), new File(out, who + "-0-perform-before.png"));
        Held h = drag(HEAD_X, HEAD_Y, 70, 0, 700, who + "-1-perform-head-right");
        note(who + " Perform, head dragged right: turn " + f(h.turnX) + ", " + f(h.turnY) + "; body held " + h.body + "; body at " + f(h.wx) + ", " + f(h.wy)
                + " (was " + f(x0) + ", " + f(y0) + "); torso " + f(h.torso) + " degrees (was " + f(torso0) + ")");
        check(h.turnX > 0.3, who + " Perform: a finger dragging the head to the right turns the head (" + f(h.turnX) + ")");
        check(!h.body && Math.abs(h.wx - x0) < 3 && Math.abs(h.wy - y0) < 3, who + " Perform: and the body stays where it stands");

        ui(open);
        Emu.sleep(4000);
        goTo(3);
        w = walker();
        x0 = w == null ? 0 : w.x;
        y0 = w == null ? 0 : w.y;
        torso0 = torsoAngle();
        h = drag(HEAD_X, HEAD_Y, 0, 150, 2500, who + "-2-perform-head-pulled-down");
        note(who + " Perform, head pulled down: turn " + f(h.turnX) + ", " + f(h.turnY) + "; body held " + h.body + "; body at " + f(h.wx) + ", " + f(h.wy)
                + "; torso " + f(h.torso) + " degrees (was " + f(torso0) + ")");
        check(h.turnY > 0.3, who + " Perform: pulled down, the head looks down (" + f(h.turnY) + ")");
        check(!h.body && Math.abs(h.wy - y0) < 3, who + " Perform: the body is not pulled down with it");
        double turned = Math.abs(h.torso - torso0);
        if (turned > 180) turned = 360 - turned;
        check(turned < 10, who + " Perform: and the body does not change its rotation (" + f(turned) + " degrees)");

        // ── Perform: a paw ──
        ui(open);
        Emu.sleep(4000);
        goTo(3);
        double[] foot = gl.tips().get("FL");
        check(foot != null, who + " has a left foot to take");
        if (foot != null) {
            foot = foot.clone();
            h = drag(foot[0], foot[1], -30, -45, 900, who + "-3-perform-foot");
            note(who + " Perform, left foot dragged up: placed " + (h.foot == null ? "nowhere" : f(h.foot[0]) + ", " + f(h.foot[1])) + "; drawn at "
                    + (h.tipFL == null ? "?" : f(h.tipFL[0]) + ", " + f(h.tipFL[1])) + " (was " + f(foot[0]) + ", " + f(foot[1]) + "); body held " + h.body);
            check(h.foot != null && !h.body, who + " Perform: a finger on a foot takes the foot, not the body");
            check(h.tipFL != null && foot[1] - h.tipFL[1] > 12, who + " Perform: and the foot comes up with the finger");
        }

        // ── Motion: the head and a hand ──
        ui(open);
        Emu.sleep(4000);
        goTo(2);
        h = drag(HEAD_X, HEAD_Y, -70, 0, 700, who + "-4-motion-head-left");
        note(who + " Motion, head dragged left: turn " + f(h.turnX) + ", " + f(h.turnY) + "; body held " + h.body);
        check(h.turnX < -0.3, who + " Motion: a finger dragging the head to the left turns the head (" + f(h.turnX) + ")");
        double[] hand = gl.tips().get("L");
        check(hand != null, who + " has a left hand to take");
        if (hand != null) {
            hand = hand.clone();
            h = drag(hand[0], hand[1], 35, -45, 900, who + "-5-motion-hand");
            note(who + " Motion, left hand dragged up: placed " + (h.hand == null ? "nowhere" : f(h.hand[0]) + ", " + f(h.hand[1])) + "; drawn at "
                    + (h.tipL == null ? "?" : f(h.tipL[0]) + ", " + f(h.tipL[1])) + " (was " + f(hand[0]) + ", " + f(hand[1]) + ")");
            check(h.hand != null, who + " Motion: a finger on a hand takes the hand");
            check(h.tipL != null && Math.hypot(h.tipL[0] - hand[0], h.tipL[1] - hand[1]) > 12, who + " Motion: and the hand goes with the finger");
        }

        // ── one that stands where it is leans when its body is pulled ──
        if (!walks) {
            ui(open);
            Emu.sleep(4000);
            goTo(3);
            double[] at = bodySpot();
            note(who + " body spot clear of the head and the paws: " + (at == null ? "none at this size" : f(at[0]) + ", " + f(at[1])));
            if (at == null) at = new double[]{245, 330};
            h = drag(at[0], at[1], 40, 0, 700, who + "-6-perform-lean");
            check(h.lean > 0.3, who + " Perform: pulled by the body it leans that way (" + f(h.lean) + ")");
            check(Math.abs(num("leanX")) < 1e-6, who + " Perform: and stands up when let go");
        }

        // ── Set up is as it was: nothing is taken ──
        ui(open);
        Emu.sleep(4000);
        goTo(0);
        h = drag(HEAD_X, HEAD_Y, 70, 0, 500, null);
        check(Math.abs(h.turnX) < 1e-6 && !h.body && h.hand == null && h.foot == null, who + " Set up: a finger on the head turns nothing (as before)");
    }

    @Test
    public void fingersTakeTheHeadAndThePaws() throws Exception {
        out = Emu.dir("live-fingers");
        Context app = Emu.ins().getTargetContext();
        String edited = null;
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            // the copy with hand edits: it no longer walks, its head has another name and turns about another point
            CharacterDoc d = CharacterAssets.load(app, CharacterAssets.TOPPS);
            JSONObject j = new JSONObject(d.json.toString());
            j.put("name", "TEST fingers edited");
            j.optJSONObject("settings").optJSONObject("walk").put("on", false);
            renameHead(j.optJSONObject("root"));
            edited = CharacterStore.save(app, CharacterOpen.read(j.toString()), null);
            check(edited != null, "the hand-edited copy is saved");

            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);
            inputs = (Inputs) roomField("inputs");
            gl = (SolverStage) roomField("glStage");
            stage = (StageView) roomField("stage");
            tabs = (TextView[]) roomField("stageTabs");

            character("Topps", () -> room.openBuiltIn(CharacterAssets.TOPPS), true);

            CharacterStore.Entry entry = null;
            for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.path.equals(edited)) entry = e;
            check(entry != null, "the hand-edited copy is on the room's shelf");
            if (entry != null) {
                final CharacterStore.Entry e = entry;
                character("Edited", () -> room.openFromFolder(e), false);
            }

            // ── the Menu's character cards have their pictures (AVA-g1) ──
            ui(() -> room.openBuiltIn(CharacterAssets.TOPPS));
            Emu.sleep(3000);
            goTo(3);
            LruCache<?, ?> pics = (LruCache<?, ?>) fieldOf(Class.forName("cc.joycreator.avatar.ui.MenuShelf"), "PICS").get(null);
            pics.evictAll();
            ui(() -> {
                try {
                    java.lang.reflect.Method m = AvatarRoomActivity.class.getDeclaredMethod("openMenu");
                    m.setAccessible(true);
                    m.invoke(room);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            long asked = SystemClock.uptimeMillis(), until = asked + 60_000, own = -1, builtIn = -1;
            while (SystemClock.uptimeMillis() < until && (own < 0 || builtIn < 0)) {
                Emu.sleep(250);
                for (Object k : pics.snapshot().keySet()) {
                    if (own < 0 && String.valueOf(k).contains("TEST fingers")) own = SystemClock.uptimeMillis() - asked;
                    if (builtIn < 0 && String.valueOf(k).contains("topps")) builtIn = SystemClock.uptimeMillis() - asked;
                }
                if (own < 0 && SystemClock.uptimeMillis() - asked > 1500 && !new File(out, "7-menu-cards-early.png").exists())
                    Emu.save(Emu.screen(), new File(out, "7-menu-cards-early.png"));
            }
            note("Menu: Topps's picture after " + builtIn + " ms, the person's own character's after " + own + " ms");
            check(own >= 0 && own < 20_000, "the Menu: the person's own character has its picture within 20 s (" + own + " ms)");
            Emu.sleep(1500);
            Emu.save(Emu.screen(), new File(out, "7-menu-cards.png"));
            int drawn = 0, blank = 0;
            StringBuilder which = new StringBuilder();
            for (Map.Entry<?, ?> e : pics.snapshot().entrySet()) {
                Bitmap b = (Bitmap) e.getValue();
                boolean has = inked(b);
                if (has) drawn++;
                else blank++;
                which.append(has ? " [drawn] " : " [BLANK] ").append(String.valueOf(e.getKey()).replaceAll(".*/", ""));
            }
            note("Menu cards:" + which);
            check(drawn >= 2 && blank == 0, "the Menu's character cards have their pictures (" + drawn + " drawn, " + blank + " blank)");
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

    /** A picture with something on it: more than a fiftieth of it is not see-through. */
    private static boolean inked(Bitmap b) {
        if (b == null || b.getWidth() == 0) return false;
        int n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2) {
                all++;
                if ((b.getPixel(x, y) >>> 24) > 40) n++;
            }
        }
        return n * 50 > all;
    }

    private static void renameHead(JSONObject n) throws Exception {
        if (n == null) return;
        if ("head".equals(n.optString("role"))) {
            n.put("name", "Noggin");
            JSONObject p = n.optJSONObject("pivot");
            if (p != null) p.put("y", p.optDouble("y") + 6);
            return;
        }
        org.json.JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) renameHead(kids.optJSONObject(i));
    }
}
