package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * AVA-p: the pilot's bend-mesh button (al-app.js {@code app.mesh}) on the phone's stage column. The button is on every stage;
 * on, the triangles each bending drawing is cut into show as thin violet lines over the character: on Set up only the part in
 * hand's (put away, its mesh goes with it), on Perform every bending drawing's. Off again, they are gone. Counted as violet pixels on the
 * stage, against the same stage with the mesh off; every step's picture is kept.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarMeshToolTest {
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder();

    @Test
    public void theBendMeshShowsWhereThePilotShowsIt() throws Exception {
        File out = Emu.dir("mesh-tool");
        Emu.watchMainThread();
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);   // (never closed: close() waits for an idle screen the room may not give)
        try {
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(4000);
            Emu.closeFirstRunDoor(room);
            TextView[] tabs = (TextView[]) get("stageTabs");
            TextView mesh = (TextView) get("meshTool");
            StringBuilder problems = new StringBuilder();

            // Set up, the left arm in hand
            stage(tabs, 0);
            String arm = idOfRole("armL");
            assertTrue("Topps has no left arm", arm != null);
            ui(() -> { if (!arm.equals(get("inHand"))) room.inHand(arm); });
            Emu.sleep(1500);
            if (mesh.getVisibility() != View.VISIBLE) problems.append("the mesh button is not on Set up\n");
            String pill = String.valueOf(((TextView) get("hintPill")).getText());   // AVA-q: the pilot's armCard says "per drawing" when the arm has several
            log.append("arm pill: ").append(pill).append('\n');
            if (!pill.contains("Three pins per drawing")) problems.append("the arm's line does not say per drawing (Topps's arm has several): ").append(pill).append('\n');
            int offSetup = violet(out, "setup-arm-off");
            Emu.tap(mesh);
            Emu.sleep(1500);
            if (!Boolean.TRUE.equals(get("meshOn"))) problems.append("the tap did not turn the mesh on\n");
            int onSetup = violet(out, "setup-arm-on");
            if (onSetup < offSetup + 150) problems.append("Set up, left arm in hand: no mesh (violet ").append(offSetup).append(" -> ").append(onSetup).append(")\n");
            ui(() -> room.inHand(arm));                              // a tap on the part in hand puts it away (the body takes the hand)
            Emu.sleep(1500);
            log.append("after the arm: in hand ").append(get("inHand")).append('\n');
            int otherOn = violet(out, "setup-other-on");
            Emu.tap(mesh);                                           // the same stage with the mesh off: the pins' own violet is not mesh
            Emu.sleep(1500);
            int otherOff = violet(out, "setup-other-off");
            if (otherOn - otherOff > (onSetup - offSetup) / 2)
                problems.append("Set up: the arm's mesh stayed after the arm was put away (violet on ").append(otherOn).append(", off ").append(otherOff).append(")\n");
            Emu.tap(mesh);                                           // on again for Perform
            Emu.sleep(600);

            // Perform: every bending drawing
            stage(tabs, 3);
            Emu.sleep(2000);
            if (mesh.getVisibility() != View.VISIBLE) problems.append("the mesh button is not on Perform\n");
            int onPerform = violet(out, "perform-on");
            Emu.tap(mesh);
            Emu.sleep(1500);
            int offPerform = violet(out, "perform-off");
            if (Boolean.TRUE.equals(get("meshOn"))) problems.append("the second tap did not turn the mesh off\n");
            if (onPerform < offPerform + 300) problems.append("Perform: no mesh over the character (violet on ").append(onPerform).append(", off ").append(offPerform).append(")\n");
            if (onPerform <= onSetup) log.append("(Perform's mesh is not larger than one arm's: ").append(onPerform).append(" vs ").append(onSetup).append(")\n");

            Log.i(Emu.TAG, "MESH\n" + log);
            assertTrue(problems + "\n" + log, problems.length() == 0);
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** Violet pixels (the mesh's line over a dark stage or the character) on the GPU stage, the picture kept as {@code name}. */
    private int violet(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        int[] r = new int[4];
        Emu.ins().runOnMainSync(() -> {
            View gl = (View) get("glStage");
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = Math.max(0, at[0]);
            r[1] = Math.max(0, at[1]);
            r[2] = Math.min(s.getWidth(), at[0] + gl.getWidth());
            r[3] = Math.min(s.getHeight(), at[1] + gl.getHeight());
        });
        int w = r[2] - r[0], h = r[3] - r[1], n = 0;
        int[] px = new int[w * h];
        s.getPixels(px, 0, w, r[0], r[1], w, h);
        for (int c : px) {
            int red = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            if (b > 110 && b > red + 35 && b > g + 55 && red > g) n++;
        }
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
        log.append(String.format(Locale.US, "%s: violet %d\n", name, n));
        return n;
    }

    private void stage(TextView[] tabs, int idx) {
        Emu.tap(tabs[idx]);
        Emu.sleep(600);
        if ((Integer) get("stageIndex") != idx) {
            log.append("(the tap on stage ").append(idx).append(" went nowhere: chosen in code)\n");
            ui(() -> call("selectStage", idx));
            Emu.sleep(600);
        }
    }

    private String idOfRole(String role) {
        CharacterDoc doc = (CharacterDoc) get("character");
        List<String> found = new ArrayList<>();
        ui(() -> doc.walk((n, d, p) -> {
            if (role.equals(n.role) && found.isEmpty()) found.add(n.id);
        }));
        return found.isEmpty() ? null : found.get(0);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private Object get(String name) {
        try {
            for (Class<?> c = room.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(room);
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void call(String name, int arg) {
        try {
            Method m = AvatarRoomActivity.class.getDeclaredMethod(name, int.class);
            m.setAccessible(true);
            m.invoke(room, arg);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
