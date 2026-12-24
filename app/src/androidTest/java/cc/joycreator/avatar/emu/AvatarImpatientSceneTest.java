package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;

/**
 * A scene in a hurry (12-24): two characters, one recorded twice over, the scene closed in the middle of the other's pass and opened
 * again, then sent to Studio: the film at a moment holds what the stage held at it.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarImpatientSceneTest extends ImpatientChecks {
    private AvatarRoomActivity a;
    private SceneRoom scenes;
    private final String[] ids = {null, null}, files = {null, null};
    private String path;

    @Test
    public void hurried() throws Exception {
        out = Emu.dir("impatient-scene");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            sc.onActivity(x -> a = x);
            Emu.sleep(3500);
            step("two characters on the stage", this::two);
            step("recorded twice over, closed halfway, opened again", this::halfway);
            step("the stage and the film", this::stageAndFilm);
        } finally {
            Emu.closeSoon(sc, 15_000);
            for (String f : files) if (f != null) io(() -> CharacterStore.remove(app, f));
            if (path != null) io(() -> SceneStore.delete(app, path));
            clean();
        }
        assertEquals("a scene in a hurry:\n" + log, 0, fails);
    }

    private void two() throws Throwable {
        Scene s = Scene.blank("hurry" + Long.toString(System.nanoTime(), 36), fresh("Hurried"), null);
        for (int i = 0; i < 2; i++) {
            CharacterDoc d = character(fresh(i == 0 ? "Left" : "Right"));
            hold(d.json, i == 0 ? "armL" : "armR", i == 0 ? LIME : YELLOW, 130);
            if (i == 1) hold(d.json, "legL", BLUE, 130);
            final int n = i;
            io(() -> files[n] = CharacterStore.save(app, d, null));
            check(files[i] != null, d.name + " is in the folder");
            ids[i] = s.addCast(d.name, d.json.getString("uid"), null).getString("id");
        }
        io(() -> path = SceneStore.save(app, s, new HashMap<>(), null, new LinkedHashMap<>(), new HashMap<>(), null));
        scenes = (SceneRoom) get(a, "sceneRoom");
        opened();
    }

    private void opened() throws Exception {
        ui(() -> {
            scenes.open(path);
            return null;
        });
        check(until(40_000, () -> {
            try {
                return scenes.isOpen() && ((Map<?, ?>) get(scenes, "docs")).size() == 2;
            } catch (Exception e) {
                return false;
            }
        }), "both characters are in the scene");
        Emu.sleep(1000);
        ui(() -> call(a, "selectStage", 3));
        Emu.sleep(2000);
    }

    private void take(String id) throws Exception {
        ui(() -> call(scenes, "setHand", id));
        Emu.sleep(1200);
        check(id.equals(scenes.hand()), "taken in hand");
    }

    private void rec() throws Exception {
        ui(() -> {
            a.toggleRecord();
            return null;
        });
    }

    private void turn(float share, long hold) {
        float[] pad = Emu.centreOf("Drag to turn the head", 8000);
        if (pad == null) throw new AssertionError("no head pad");
        Emu.drag(pad[0], pad[1], pad[0] + pad[2] * share, pad[1], 250, hold);
    }

    private Take of(String id) throws Exception { return (Take) ((Map<?, ?>) get(scenes, "takes")).get(id); }

    private static int n(Take t) { return t == null ? 0 : t.n; }

    private void halfway() throws Throwable {
        take(ids[0]);
        rec();
        turn(.35f, 2500);
        rec();
        Emu.sleep(700);
        Take one = of(ids[0]);
        String first = one == null ? "" : one.toJson().toString();
        rec();
        turn(-.35f, 3000);
        rec();
        Emu.sleep(700);
        Take two = of(ids[0]);
        check(n(one) > 0 && n(two) > 0 && !first.equals(two.toJson().toString()), "recorded twice over: " + n(one) + ", then " + n(two) + " frames");
        String kept = two == null ? "" : two.toJson().toString();
        take(ids[1]);
        rec();
        turn(.3f, 2500);                                                          // and the scene is closed with the pass still going
        ui(() -> {
            scenes.close(true);
            return null;
        });
        Emu.sleep(1200);
        shot("1-closed");
        io(() -> { });
        opened();
        check(of(ids[0]) != null && kept.equals(of(ids[0]).toJson().toString()), "opened again: the first one's second pass is there (" + n(of(ids[0])) + " frames)");
        check(n(of(ids[1])) > 10, "and what the other did up to the closing (" + n(of(ids[1])) + " frames)");
        check(!Boolean.TRUE.equals(get(a, "wasRecording")), "nothing is recording any more");
        shot("2-opened-again");
    }

    private void stageAndFilm() throws Throwable {
        ui(() -> {
            scenes.playAll();
            return null;
        });
        double[] at = {-1};
        boolean came = until(30_000, () -> {
            double ph = scenes.clock().ph;
            if (ph < 1.4 || ph > 2) return false;
            at[0] = ph;
            return true;
        });
        Bitmap s = Emu.screen();
        double after = scenes.clock().ph;
        Emu.save(s, new File(out, "3-stage.png"));
        check(came, String.format(java.util.Locale.ROOT, "the scene plays (seen between %.2f and %.2f s)", at[0], after));
        ui(() -> {
            scenes.stopAll();
            scenes.sendToStudio(false);
            return null;
        });
        FaditorEditorActivity st = studio(2);
        shot("4-studio");
        Bitmap f = film(st, Math.round(Math.max(1.4, at[0]) * 1000) + 100, "5", null);
        double[][] on = {at(s, LIME), at(s, YELLOW), at(s, BLUE)}, in = {at(f, LIME), at(f, YELLOW), at(f, BLUE)};
        boolean all = true;
        String[] who = {"the left one's hand", "the right one's hand", "the right one's foot"};
        for (int i = 0; i < 3; i++) {
            check(on[i] != null && in[i] != null, "what " + who[i] + " holds is on the stage and in the film: " + said(on[i]) + " / " + said(in[i]));
            all &= on[i] != null && in[i] != null;
        }
        if (all) {
            double[] p = shape(on, s.getWidth(), s.getHeight()), q = shape(in, f.getWidth(), f.getHeight());
            double off = Math.hypot(p[0] - q[0], p[1] - q[1]);
            check(off < .06, String.format(java.util.Locale.ROOT, "they stand to each other as on the stage (%.3f,%.3f and %.3f,%.3f: off by %.3f)", p[0], p[1], q[0], q[1], off));
        }
        ui(() -> {
            st.finish();
            return null;
        });
    }
}
