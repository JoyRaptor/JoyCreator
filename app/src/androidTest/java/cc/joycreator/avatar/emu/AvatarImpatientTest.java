package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.LimbOps;
import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.file.Stances;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * Avatar Studio in a hurry (12-24), in the real room: a character of sixty parts and more, a limb removed that a mask, a stance and a
 * carried drawing hang on, a drawing swapped for one of another size, Undo through all of it and Redo back, the file read again, a take
 * recorded twice over, then Send to Studio: what the character held on the stage is held the same way in the film.
 * The room's own code from before the fixes builds with this test and fails it.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarImpatientTest extends ImpatientChecks {
    private AvatarRoomActivity a;
    private String path;

    @Test
    public void hurried() throws Exception {
        out = Emu.dir("impatient");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            sc.onActivity(x -> a = x);
            Emu.sleep(3500);
            step("sixty parts, one gone, one swapped, undone and redone", this::parts);
            step("a take recorded twice over", this::twice);
            step("the stage and the film", this::stageAndFilm);
        } finally {
            Emu.closeSoon(sc, 15_000);
            if (path != null) io(() -> CharacterStore.remove(app, path));
            clean();
        }
        assertEquals("in a hurry:\n" + log, 0, fails);
    }

    private RoomEdit edit() throws Exception { return (RoomEdit) get(a, "edit"); }

    private JSONObject doc() throws Exception { return edit().doc().json; }

    private void door(String field, String id, int colour, int w, int h, boolean look) throws Exception {
        File f = new File(app.getCacheDir(), "impatient-" + colour + "-" + w + ".png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(square(colour, w, h));
        }
        String was = edit().undoName();
        int steps = ((java.util.List<?>) get(edit(), "undo")).size();
        ui(() -> {
            field(a.getClass(), field).set(a, id);
            return call(a, "pictureDoor", Uri.fromFile(f), look);
        });
        boolean came = until(30_000, () -> {
            try {
                return ((java.util.List<?>) get(edit(), "undo")).size() > steps;
            } catch (Exception e) {
                return false;
            }
        });
        if (!came) throw new AssertionError("the picture did not come in (still at " + was + ")");
        f.delete();
    }

    private String limb(String role) throws Exception { return byRole(doc().getJSONObject("root"), role).getString("id"); }

    private void parts() throws Throwable {
        CharacterDoc d = character(fresh("Hurried"));
        ui(() -> call(a, "adopt", d, null, true));
        ui(() -> call(a, "showCharacter"));
        Emu.sleep(1500);
        String start = tree(doc());
        final Random r = new Random(5);

        door("riderFor", limb("armL"), LIME, 120, 120, false);
        door("riderFor", limb("armR"), YELLOW, 120, 120, false);
        door("riderFor", limb("legL"), BLUE, 120, 120, false);
        String yellow = byName("impatient", limb("armR"));
        // copies until there are sixty parts and more, one after another, as fast as the button goes
        String[] last = {null};
        for (int i = 0; i < 12 && parts(doc().getJSONObject("root")) < 70; i++) {
            final String of = i % 2 == 0 ? limb("legR") : limb("armL");
            ui(() -> {
                a.limbEdit("Copy a limb", of, (x, s) -> last[0] = LimbOps.copy(x, of, r));
                return null;
            });
        }
        int many = parts(doc().getJSONObject("root"));
        check(many >= 60, "a character of " + many + " parts");
        // things hung on the last copy: a mask on the head, a stance, a drawing it carries
        final String copy = last[0], head = byRole(doc().getJSONObject("root"), "head").getString("id");
        String[] stance = {null};
        ui(() -> edit().apply("Hide where a layer is", x -> PartOps.addMask(PartOps.find(x.json.getJSONObject("root"), head), copy, true)));
        ui(() -> edit().apply("Add a stance", x -> {
            JSONObject p = Stances.add(x.json, "Hurried");
            stance[0] = p.getString("id");
            Stances.entry(p, copy).put("dx", 10);
        }));
        door("riderFor", copy, 0xFFFF00FF, 60, 60, false);
        ui(() -> {
            a.limbEdit("Remove a limb", copy, (x, s) -> LimbOps.remove(x, copy));
            return null;
        });
        check(PartOps.find(doc().getJSONObject("root"), copy) == null, "the limb others hung on is gone");
        door("lookFor", yellow, YELLOW, 200, 100, true);                         // a drawing of another size
        Emu.sleep(1500);
        shot("1-sixty-parts");
        String end = tree(doc());
        int steps = ((java.util.List<?>) get(edit(), "undo")).size();

        View undo = (View) get(a, "undoButton"), redo = (View) get(a, "redoButton");
        int presses = 0;
        while (edit().undoName() != null && presses++ < 60) ui(undo::performClick);
        Emu.sleep(1200);
        shot("2-undone");
        check(presses == steps, "one press of Undo a step (" + presses + " for " + steps + ")");
        check(tree(doc()).equals(start), "undone all the way, it is the character it was");
        check(withoutPicture(doc()).isEmpty(), "and every part has its drawing " + withoutPicture(doc()));
        for (int i = 0; i < steps; i++) ui(redo::performClick);
        Emu.sleep(1200);
        check(tree(doc()).equals(end), "redone, it is what it was before");
        check(withoutPicture(doc()).isEmpty(), "and every part has its drawing " + withoutPicture(doc()));
        ui(undo::performClick);                                                   // the swap alone, back and forth
        Emu.sleep(800);
        shot("3-swap-undone");
        check(withoutPicture(doc()).isEmpty(), "the swapped drawing undone: every part has its drawing " + withoutPicture(doc()));
        double[] back = at(Emu.screen(), YELLOW);
        check(back != null, "and the old drawing is on the stage: " + said(back));
        ui(redo::performClick);
        kept("the hurried character");
    }

    private String byName(String start, String of) throws Exception {
        return LimbOps.riders(doc().getJSONObject("root"), PartOps.find(doc().getJSONObject("root"), of)).get(0).getString("id");
    }

    /** Saved, and its file opens again as it stands on the stage. */
    private void kept(String what) throws Exception {
        ui(() -> {
            a.saveNow();
            return null;
        });
        until(60_000, () -> {
            try {
                return Boolean.FALSE.equals(get(a, "unsaved")) && get(a, "characterPath") != null;
            } catch (Exception e) {
                return false;
            }
        });
        path = (String) get(a, "characterPath");
        CharacterDoc[] file = {null};
        io(() -> file[0] = path == null ? null : CharacterStore.read(app, path));
        check(file[0] != null, what + ": its file opens again");
        if (file[0] != null) check(tree(file[0].json).equals(tree(doc())), what + ": the file holds what is on the stage");
    }

    private Take take() throws Exception { return ((Inputs) get(a, "inputs")).recorder.take(); }

    private void record(float x, float y) throws Exception {
        ui(() -> {
            a.toggleRecord();
            return null;
        });
        float[] pad = Emu.centreOf("Drag to turn the head", 5000);
        if (pad == null) throw new AssertionError("no head pad");
        Emu.drag(pad[0], pad[1], pad[0] + pad[2] * x, pad[1] + pad[3] * y, 300, 2500);
        ui(() -> {
            a.toggleRecord();
            return null;
        });
        Emu.sleep(800);
    }

    private void twice() throws Throwable {
        ui(() -> call(a, "selectStage", 3));
        Emu.sleep(2500);
        record(.35f, 0);
        Take one = take();
        check(one != null && one.n > 0, "the first pass: " + (one == null ? 0 : one.n) + " frames");
        String first = one == null ? "" : one.toJson(null).toString();
        record(-.35f, 0);
        Take two = take();
        check(two != null && one != null && !first.equals(two.toJson(null).toString()), "the second pass over it: " + (two == null ? 0 : two.n) + " frames");
        String second = two == null ? "" : two.toJson(null).toString();
        ui(() -> {                                                                // the dot tapped twice by mistake
            a.toggleRecord();
            a.toggleRecord();
            return null;
        });
        Emu.sleep(600);
        check(take() != null && two != null && take().n == two.n, "the dot tapped twice leaves the take as long as it was (" + (take() == null ? "gone" : take().n) + ")");
        for (int i = 0; i < 6 && take() != null; i++) ui(() -> edit().undo());
        check(take() == null, "Undo takes the passes away, one by one");
        for (int i = 0; i < 6 && edit().redoName() != null; i++) ui(() -> edit().redo());
        check(take() != null && two != null && take().n == two.n, "Redo brings them back (" + (take() == null ? "none" : take().n) + " frames)");
        kept("with its take");
    }

    private void stageAndFilm() throws Throwable {
        Take t = take();
        double sec = t.seconds() * .5;
        ui(() -> {
            ((Inputs) get(a, "inputs")).recorder.scrubTo(sec);
            return null;
        });
        Emu.sleep(3500);
        Bitmap s = Emu.screen();
        Emu.save(s, new File(out, "4-stage.png"));
        ui(() -> {
            a.exportNow();
            return null;
        });
        if (Emu.find("Send to Studio", 60_000) == null) throw new AssertionError("no Send to Studio");
        Emu.sleep(500);
        Emu.tapText("Send to Studio", 5000);
        Emu.tapText("A new project", 10_000);
        FaditorEditorActivity st = studio(1);
        shot("5-studio");
        Bitmap f = film(st, Math.round(sec * 1000), "6", null);
        double[][] on = {at(s, LIME), at(s, YELLOW), at(s, BLUE)}, in = {at(f, LIME), at(f, YELLOW), at(f, BLUE)};
        String[] who = {"left hand", "right hand (swapped)", "foot"};
        boolean all = true;
        for (int i = 0; i < 3; i++) {
            check(on[i] != null && in[i] != null, "what the " + who[i] + " holds is on the stage and in the film: " + said(on[i]) + " / " + said(in[i]));
            all &= on[i] != null && in[i] != null;
        }
        if (!all) return;
        // the same picture at another size and place: the three squares make the same triangle
        double[] p = shape(on, s.getWidth(), s.getHeight()), q = shape(in, f.getWidth(), f.getHeight());
        double off = Math.hypot(p[0] - q[0], p[1] - q[1]);
        check(off < .06, String.format(java.util.Locale.ROOT, "they stand to each other as on the stage (%.3f,%.3f and %.3f,%.3f: off by %.3f)", p[0], p[1], q[0], q[1], off));
        check(Math.abs(p[2] / q[2] - 1) < .25, String.format(java.util.Locale.ROOT, "and the swapped one is as big for him as on the stage (%.4f, %.4f)", p[2], q[2]));
        ui(() -> {
            st.finish();
            return null;
        });
    }

    /** The third point seen from the first two (the line between them being 1 long), and the second one's area against that line. */
    private static double[] shape(double[][] at, int w, int h) {
        double ax = at[0][0] * w, ay = at[0][1] * h, bx = at[1][0] * w - ax, by = at[1][1] * h - ay, cx = at[2][0] * w - ax, cy = at[2][1] * h - ay, l = bx * bx + by * by;
        return new double[]{(cx * bx + cy * by) / l, (cy * bx - cx * by) / l, at[1][2] * w * h / l};
    }
}
