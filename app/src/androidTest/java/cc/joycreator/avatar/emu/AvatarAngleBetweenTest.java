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

import org.json.JSONArray;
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
import cc.joycreator.avatar.ui.AnglePad;
import cc.joycreator.avatar.ui.LandmarksScreen;

/**
 * The owner's note of 12-27 (AVA-g3): "in the setup ... I can't select the in between that angles to change them". The head's
 * angle pad draws a small diamond between the drawing on show and each neighbour; a tap on one must open the landmarks on those
 * two drawings (what shapes the in-between), as on the design page. Before, the tap only picked the nearest dot. Built-in Topps,
 * then a copy with a hand edit (the Left Quarter dot moved). Pictures: files/avatar-emu/angle-between.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarAngleBetweenTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private AvatarRoomActivity room;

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

    private static JSONObject head(JSONObject n) {
        if (n == null) return null;
        if ("head".equals(n.optString("role"))) return n;
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject h = head(kids.optJSONObject(i));
            if (h != null) return h;
        }
        return null;
    }

    private static JSONObject kidNamed(JSONObject set, String name) {
        JSONArray kids = set.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) if (name.equals(kids.optJSONObject(i).optString("name"))) return kids.optJSONObject(i);
        return null;
    }

    private static AnglePad pad(View v) {
        if (v instanceof AnglePad && v.isShown()) return (AnglePad) v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                AnglePad p = pad(((ViewGroup) v).getChildAt(i));
                if (p != null) return p;
            }
        }
        return null;
    }

    /** A finger's tap on the pad at a turn (-1..1 each way; the pad's own mapping: the middle 80%). */
    private void tapPad(AnglePad p, double x, double y) {
        int[] at = new int[2];
        p.getLocationOnScreen(at);
        float sx = (float) (at[0] + (x * 0.4 + 0.5) * p.getWidth()), sy = (float) (at[1] + (y * 0.4 + 0.5) * p.getHeight());
        long t0 = SystemClock.uptimeMillis();
        Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, sx, sy);
        SystemClock.sleep(60);
        Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, sx, sy);
        Emu.sleep(1500);
    }

    private void character(String who, Runnable open) throws Exception {
        ui(open);
        Emu.sleep(4000);
        Emu.tap(((TextView[]) fieldOf(AvatarRoomActivity.class, "stageTabs").get(room))[0]);      // Set up
        Emu.sleep(2000);
        JSONObject set = head(room.doc().json.optJSONObject("root"));
        JSONObject front = kidNamed(set, "Frontal"), quarter = kidNamed(set, "Left Quarter");
        check(front != null && quarter != null, who + " has the drawings Frontal and Left Quarter");
        if (front == null || quarter == null) return;
        final String setId = set.optString("id");
        ui(() -> room.openPart(setId));
        Emu.sleep(2500);
        AnglePad[] p = {null};
        ui(() -> p[0] = pad(room.getWindow().getDecorView()));
        check(p[0] != null, who + ": the head's card shows the angle pad");
        if (p[0] == null) return;
        LandmarksScreen marks = (LandmarksScreen) fieldOf(AvatarRoomActivity.class, "landmarks").get(room);
        JSONArray a = front.optJSONArray("at"), b = quarter.optJSONArray("at");
        double mx = (a.optDouble(0) + b.optDouble(0)) / 2, my = (a.optDouble(1) + b.optDouble(1)) / 2;
        Emu.save(Emu.screen(), new File(out, who + "-1-pad.png"));

        tapPad(p[0], mx, my);
        Emu.save(Emu.screen(), new File(out, who + "-2-after-diamond-tap.png"));
        String ga = marks.isOpen() ? (String) fieldOf(LandmarksScreen.class, "aId").get(marks) : null;
        String gb = marks.isOpen() ? (String) fieldOf(LandmarksScreen.class, "bId").get(marks) : null;
        check(marks.isOpen(), who + ": a tap on the diamond between Frontal and Left Quarter opens the in-between (the landmarks)");
        check(front.optString("id").equals(ga) && quarter.optString("id").equals(gb), who + ": on those two drawings (" + ga + ", " + gb + ")");
        if (marks.isOpen()) {
            ui(() -> room.closeLandmarks());
            Emu.sleep(1500);
        }

        ui(() -> p[0] = pad(room.getWindow().getDecorView()));
        if (p[0] != null) {
            tapPad(p[0], b.optDouble(0), b.optDouble(1));
            check(!marks.isOpen(), who + ": a tap on a dot is still a tap on that dot (the landmarks stay shut)");
            Emu.save(Emu.screen(), new File(out, who + "-3-after-dot-tap.png"));
            if (marks.isOpen()) ui(() -> room.closeLandmarks());
        }
    }

    private static JSONObject partNamed(JSONObject n, String name) {
        if (name.equals(n.optString("name"))) return n;
        JSONArray kids = n.optJSONArray("kids");
        for (int i = 0; kids != null && i < kids.length(); i++) {
            JSONObject h = partNamed(kids.optJSONObject(i), name);
            if (h != null) return h;
        }
        return null;
    }

    private float[] padPx(AnglePad p, double x, double y) {
        int[] at = new int[2];
        p.getLocationOnScreen(at);
        return new float[]{(float) (at[0] + (x * 0.4 + 0.5) * p.getWidth()), (float) (at[1] + (y * 0.4 + 0.5) * p.getHeight())};
    }

    /** The drawing of the set on the stage now: asked of the stage where it can say (the build with the drag), else null. */
    private String picked(String setId) {
        try {
            Object gl = fieldOf(AvatarRoomActivity.class, "glStage").get(room);
            return (String) gl.getClass().getMethod("picked", String.class).invoke(gl, setId);
        } catch (Exception e) {
            return null;
        }
    }

    private double[] drawnAt(String id) throws Exception {
        cc.joycreator.avatar.ui.SolverStage gl = (cc.joycreator.avatar.ui.SolverStage) fieldOf(AvatarRoomActivity.class, "glStage").get(room);
        double[] m = gl.matrix(id);
        return m == null ? null : m.clone();
    }

    private static String f1(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    private void holdAt(long t0, float[] from, float[] to) {
        for (int i = 1; i <= 15; i++) {
            SystemClock.sleep(20);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, from[0] + (to[0] - from[0]) * i / 15f, from[1] + (to[1] - from[1]) * i / 15f);
        }
        for (int i = 0; i < 20; i++) {
            SystemClock.sleep(50);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, to[0], to[1]);
        }
    }

    /**
     * The owner's third meaning (12-29, "at least parity" with the design page): a finger dragged across the pad turns the head
     * with it, part-way between two drawings while it is between their dots, and the nearest drawing stays when it lifts.
     */
    private void dragAcross(String who, Runnable open) throws Exception {
        ui(open);
        Emu.sleep(4000);
        Emu.tap(((TextView[]) fieldOf(AvatarRoomActivity.class, "stageTabs").get(room))[0]);      // Set up
        Emu.sleep(2000);
        JSONObject set = head(room.doc().json.optJSONObject("root"));
        JSONObject front = kidNamed(set, "Frontal"), quarter = kidNamed(set, "Left Quarter"), profile = kidNamed(set, "Left Profile");
        check(front != null && quarter != null && profile != null, who + " has Frontal, Left Quarter and Left Profile");
        if (front == null || quarter == null || profile == null) return;
        final String setId = set.optString("id");
        ui(() -> room.openPart(setId));
        Emu.sleep(2500);
        AnglePad[] p = {null};
        ui(() -> p[0] = pad(room.getWindow().getDecorView()));
        check(p[0] != null, who + ": the head's card shows the angle pad (for the drag)");
        if (p[0] == null) return;
        JSONArray a = front.optJSONArray("at"), b = quarter.optJSONArray("at"), c = profile.optJSONArray("at");
        String noseF = partNamed(front, "Nose").optString("id"), noseQ = partNamed(quarter, "Nose").optString("id");
        tapPad(p[0], a.optDouble(0), a.optDouble(1));                                        // Frontal on show to start from
        ui(() -> p[0] = pad(room.getWindow().getDecorView()));
        double[] rest = drawnAt(noseF);

        float[] from = padPx(p[0], a.optDouble(0), a.optDouble(1));
        float[] mid = padPx(p[0], a.optDouble(0) * 0.65 + b.optDouble(0) * 0.35, a.optDouble(1) * 0.65 + b.optDouble(1) * 0.35);
        float[] end = padPx(p[0], c.optDouble(0), c.optDouble(1));
        long t0 = SystemClock.uptimeMillis();
        Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, from[0], from[1]);
        holdAt(t0, from, mid);
        double[] part = drawnAt(noseF);
        if (part == null) part = drawnAt(noseQ);
        double moved = rest == null || part == null ? 0 : Math.hypot(part[4] - rest[4], part[5] - rest[5]);
        note(who + " held a third of the way from Frontal to Left Quarter: the nose is drawn " + f1(moved) + " px from where Frontal has it; on show " + picked(setId));
        Emu.save(Emu.screen(), new File(out, who + "-4-drag-part-way.png"));
        check(moved > 1.5, who + ": dragged part-way to the next dot, the head is drawn part-way (the nose moved " + f1(moved) + " px)");

        holdAt(t0, mid, end);
        String held = picked(setId);
        Emu.save(Emu.screen(), new File(out, who + "-5-drag-held-on-profile.png"));
        check(profile.optString("id").equals(held), who + ": held on the Left Profile dot, the stage shows Left Profile before the finger lifts (" + held + ")");
        Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, end[0], end[1]);
        Emu.sleep(1500);
        Object parts = fieldOf(AvatarRoomActivity.class, "parts").get(room);
        String trying = (String) fieldOf(parts.getClass(), "trying").get(parts);
        Emu.save(Emu.screen(), new File(out, who + "-6-drag-let-go.png"));
        check(profile.optString("id").equals(trying), who + ": let go there, Left Profile stays the drawing in hand (" + trying + ")");
        String after = picked(setId);
        check(after == null || profile.optString("id").equals(after), who + ": and on the stage (" + after + ")");
        LandmarksScreen marks = (LandmarksScreen) fieldOf(AvatarRoomActivity.class, "landmarks").get(room);
        check(!marks.isOpen(), who + ": a drag across a diamond opens nothing");
        if (marks.isOpen()) ui(() -> room.closeLandmarks());
    }

    @Test
    public void aDiamondOpensTheInBetween() throws Exception {
        out = Emu.dir("angle-between");
        Context app = Emu.ins().getTargetContext();
        String edited = null;
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            CharacterDoc d = CharacterAssets.load(app, CharacterAssets.TOPPS);
            JSONObject j = new JSONObject(d.json.toString());
            j.put("name", "TEST between edited");
            kidNamed(head(j.optJSONObject("root")), "Left Quarter").put("at", new JSONArray("[-0.6,-0.2]"));      // the hand edit: its dot moved
            edited = CharacterStore.save(app, CharacterOpen.read(j.toString()), null);

            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);

            character("Topps", () -> room.openBuiltIn(CharacterAssets.TOPPS));
            dragAcross("Topps", () -> room.openBuiltIn(CharacterAssets.TOPPS));
            CharacterStore.Entry entry = null;
            for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.path.equals(edited)) entry = e;
            check(entry != null, "the hand-edited copy is on the room's shelf");
            if (entry != null) {
                final CharacterStore.Entry e = entry;
                character("Edited", () -> room.openFromFolder(e));
                dragAcross("Edited", () -> room.openFromFolder(e));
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
}
