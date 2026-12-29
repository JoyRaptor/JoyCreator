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
}
