package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.avatar.face.FaceCapture;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Inputs;

/**
 * "Pins 1 and 2 follow my shoulders, 4 and 5 sway" said to the real Joybot in the real Avatar Studio, the AI's side scripted
 * ({@link ScriptedAi}), on the owner's Topps: missing pins are noticed with a fix to offer, pins are added where they are said to be,
 * named, wired, each change taken back by name; and in Perform his body moves with the camera's shoulders. Pictures:
 * pictures/joybot-rig.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotRigTest extends ImpatientChecks {
    private AvatarRoomActivity a;
    private ScriptedAi ai;
    private volatile boolean feeding = true;
    private volatile float up;

    private JSONObject doc() throws Exception { return ((CharacterDoc) get(a, "character")).json; }

    private String now() throws Exception { return ui(() -> tree(doc())); }

    /** One tool called with these arguments (key, value ...), said by the person as {@code words}. Returns what the tool told Joybot. */
    private String say(String words, String tool, Object... args) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < args.length; i += 2) o.put((String) args[i], args[i + 1]);
        ai.ask(app, words, "There.", ScriptedAi.calls(tool, o));
        return ai.said();
    }

    private JSONObject body() throws Exception { return byRole(doc().getJSONObject("root"), "torso"); }

    /** Each pin of Topps' body: its own name or number, and the signals that move it. */
    private String wired() throws Exception {
        return ui(() -> {
            JSONObject mesh = body().optJSONObject("mesh");
            JSONArray pins = mesh == null ? new JSONArray() : mesh.getJSONArray("pins"), sh = body().optJSONArray("shapes");
            List<String> out = new ArrayList<>();
            for (int i = 0; i < pins.length(); i++) {
                JSONObject p = pins.getJSONObject(i);
                StringBuilder b = new StringBuilder(p.optBoolean("own") ? p.getString("name") : String.valueOf(i + 1)).append(':');
                for (int j = 0; sh != null && j < sh.length(); j++)
                    if (sh.getJSONObject(j).getJSONObject("d").has(p.getString("id")) && !"fix".equals(sh.getJSONObject(j).optString("id"))) b.append(' ').append(sh.getJSONObject(j).optString("sig"));
                out.add(b.toString());
            }
            return String.join(", ", out);
        });
    }

    /** The labels of the dots on the picture now. */
    private String shown() throws Exception {
        return ui(() -> {
            Object marks = get(get(a, "stage"), "marks");
            List<String> out = new ArrayList<>();
            if (marks != null) for (Object d : (List<?>) call(marks, "dots")) out.add(String.valueOf(get(d, "label")));
            return String.join(", ", out);
        });
    }

    private static double apart(Bitmap a, Bitmap b) {
        int n = 0, all = 0;
        for (int y = a.getHeight() / 10; y < a.getHeight() / 2; y += 2) for (int x = 0; x < a.getWidth(); x += 2, all++) if (a.getPixel(x, y) != b.getPixel(x, y)) n++;
        return n / (double) all;
    }

    @Test
    public void riggedByTalking() throws Exception {
        out = Emu.dir("joybot-rig");
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        a = Emu.resumed(AvatarRoomActivity.class, 60_000);
        try (ScriptedAi s = new ScriptedAi()) {
            ai = s;
            step("wiring", this::wiring);
            step("by talking and by hand, mixed", this::mixed);
            step("in Perform", this::perform);
            step("what a layer is", this::roles);
        } finally {
            feeding = false;
        }
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    private void wiring() throws Exception {
        ai.ask(app, "open topps in set up", "There.", ScriptedAi.calls("avatar_open", new JSONObject().put("name", "built-in topps")),
                ScriptedAi.calls("avatar_stage", new JSONObject().put("stage", "set up")));
        Emu.sleep(2500);
        check("Topps".equals(ui(a::characterName)), "Joybot opened Topps");
        for (String t : new String[]{"avatar_pins", "avatar_pin_follow", "avatar_pin_add", "avatar_pin_name", "avatar_rig_part"}) check(ai.offered.contains(" " + t + " "), "Joybot is offered " + t);
        String start = now();

        // nothing there yet: said, with what to do, and nothing changes
        String r = say("on his body, pins 1 and 2 follow my shoulders", "avatar_pin_follow", "part", "torso", "pins", "1 and 2", "follow", "my shoulders");
        check(now().equals(start) && r.contains("no pins yet") && r.contains("avatar_pin_add"), "no pins on his body: he says so and how to fix it (" + r + ")");

        r = say("put one on each shoulder", "avatar_pin_add", "part", "torso", "at", "left shoulder");
        check(wired().equals("1:") && r.contains("Pin 1 is on") && r.contains("top right"), "a pin on his left shoulder, the picture's right (" + r + ")");
        String one = now();
        r = say("and the other", "avatar_pin_add", "part", "torso", "at", "opposite 1");
        check(wired().equals("1:, 2:") && r.contains("Pin 2 is on") && r.contains("top left"), "and one opposite (" + r + ")");
        shot("1-two-pins");
        check(shown().equals("1, 2"), "and both show on the picture with their numbers (" + shown() + ")");

        // the owner's sentence: two calls in one breath, the second for pins that are not there
        ai.ask(app, "pins 1 and 2 follow my shoulders, 4 and 5 sway", "Done, but there's no 4 and 5.",
                ScriptedAi.calls("avatar_pin_follow", new JSONObject().put("part", "torso").put("pins", "1 and 2").put("follow", "my shoulders"),
                        "avatar_pin_follow", new JSONObject().put("part", "torso").put("pins", "4 and 5").put("follow", "sway")));
        r = ai.said();
        check(wired().equals("1: shrugL, 2: shrugR"), "each follows the shoulder on its side (" + wired() + ")");
        check(r.contains("Pin 1 follows your right shoulder") && r.contains("Pin 2 follows your left shoulder"), "told as in a mirror (" + r + ")");
        check(r.contains("There is no pin 4 or 5"), "the missing pins are noticed");
        check(r.contains("slides along") && r.contains("“bottom”"), "and that nothing holds the rest still, with the fix");

        say("yes, hold the bottom still", "avatar_pin_add", "part", "torso", "at", "bottom", "name", "Holds still");
        say("add the hem ones", "avatar_pin_add", "part", "torso", "at", "lower left", "name", "Left hem");
        say("both", "avatar_pin_add", "part", "torso", "at", "opposite left hem");
        r = say("call it right hem", "avatar_pin_name", "part", "torso", "pin", "5", "name", "Right hem");
        check(wired().equals("1: shrugL, 2: shrugR, Holds still:, Left hem:, Right hem:"), "five pins, three of them by name (" + wired() + ") " + r);
        String named = now();
        r = say("4 and the right hem sway, a bit less", "avatar_pin_follow", "part", "torso", "pins", "4 and right hem", "follow", "sway", "percent", 60);
        check(wired().equals("1: shrugL, 2: shrugR, Holds still:, Left hem: rock, Right hem: rock"), "4 and 5 sway (" + wired() + ")");
        check(!r.contains("To tell the person"), "and nothing is missing any more (" + r + ")");
        shot("2-wired");
        check(shown().equals("1, 2, Holds still, Left hem, Right hem"), "all five show with their names (" + shown() + ")");
        String all = now();

        r = say("what do his pins do?", "avatar_pins", "part", "torso");
        check(now().equals(all) && r.contains("3 (Holds still), bottom, holds still") && r.contains("4 (Left hem)") && r.contains("to and fro"), "he can say what each does (" + r + ")");
        r = say("pin 1 follows the moon", "avatar_pin_follow", "part", "torso", "pins", "1", "follow", "the moon");
        check(now().equals(all) && r.contains("the moon") && r.contains("A pin can follow"), "the moon is refused in words, nothing changes (" + r + ")");
        r = say("a pin in Narnia", "avatar_pin_add", "part", "torso", "at", "Narnia");
        check(now().equals(all) && r.contains("no place I know"), "so is Narnia (" + r + ")");

        // each change goes back by its own name, one at a time
        r = say("undo that", "avatar_undo");
        check(now().equals(named) && r.contains("pins Left hem, Right hem follow sway"), "\"undo that\" takes the swaying off, by name (" + r + ")");
        r = say("undo that", "avatar_undo");
        check(wired().endsWith("Left hem:, 5:") && r.contains("pin 5 is called Right hem"), "then the name (" + r + ")");
        r = say("undo that", "avatar_undo");
        check(r.contains("a pin at opposite left hem"), "then the pin (" + r + ")");
        say("undo that", "avatar_undo");
        say("undo that", "avatar_undo");
        r = say("undo that", "avatar_undo");
        check(wired().equals("1:, 2:") && r.contains("pins 1, 2 follow my shoulders"), "then the shoulders (" + r + ")");
        say("undo that", "avatar_undo");
        check(now().equals(one), "then the second pin");
        say("undo that", "avatar_undo");
        check(now().equals(start), "and Topps is as he came");
        check(!shown().startsWith("1"), "with no pin left on the picture (" + shown() + ")");
        for (int i = 0; i < 8; i++) say("redo", "avatar_undo", "redo", true);
        check(now().equals(all), "redo brings all of it back (" + wired() + ")");
    }

    private interface Act { void run() throws Exception; }

    /** What Undo would take back now, named by the room. */
    private String top() throws Exception {
        return ui(() -> ((cc.joycreator.avatar.ui.RoomEdit) get(a, "edit")).undoName());
    }

    /** Steps by talking and by hand in turn, all taken back the same way they came, then put back. */
    private void mixed() throws Exception {
        List<String> was = new ArrayList<>(), names = new ArrayList<>();
        String body = ui(() -> byRole(doc().getJSONObject("root"), "torso").getString("id"));
        Act[] steps = {
                () -> say("name 1", "avatar_pin_name", "part", "torso", "pin", "1", "name", "Shoulder"),
                () -> ui(() -> {                                              // by hand: a pin dragged on the picture
                    org.json.JSONArray pins = byRole(doc().getJSONObject("root"), "torso").getJSONObject("mesh").getJSONArray("pins");
                    JSONObject q = pins.getJSONObject(3);
                    a.commit(body, q.getString("id"), q.getDouble("x") + 14, q.getDouble("y") + 9, null);
                    return null;
                }),
                () -> say("hem follows my head", "avatar_pin_follow", "part", "torso", "pins", "right hem", "follow", "the head"),
                () -> ui(() -> { a.eye(a.inHandNode()); return null; }),      // by hand: the body hidden
                () -> ui(() -> { a.eye(a.inHandNode()); return null; }),      // and shown
                () -> say("one more", "avatar_pin_add", "part", "torso", "at", "middle", "name", "Belly"),
                () -> ui(() -> {                                              // by hand: posing a shape of a pin, as from its card
                    JSONArray sh = byRole(doc().getJSONObject("root"), "torso").getJSONArray("shapes");
                    a.poseShape(sh.getJSONObject(sh.length() - 1).getString("id"));
                    return null;
                }),
                () -> say("belly breathes", "avatar_pin_follow", "part", "torso", "pins", "belly", "follow", "breathing")};
        for (Act x : steps) {
            String before = now();
            x.run();
            if (now().equals(before)) continue;                               // (posing a shape is no step)
            was.add(before);
            names.add(top());
        }
        String end = now();
        check(was.size() == 7, "seven steps, each one step (" + names + ")");
        check(shown().contains("Belly") && ui(() -> get(a, "posingShape")) == null, "talking while a shape is posed shows the pins again (" + shown() + ")");
        // by talking, his own goes at once; the hand's is asked about first, and nothing changes meanwhile
        String r = say("undo that", "avatar_undo");
        check(now().equals(was.get(6)) && r.contains("Took back Joybot's change"), "his last step goes, by name (" + r + ")");
        say("undo that", "avatar_undo");
        check(now().equals(was.get(5)), "and the one before it");
        String here = now();
        r = say("undo that", "avatar_undo");
        check(now().equals(here) && r.contains("is yours, not mine"), "the hand's step is asked about, not taken (" + r + ")");
        for (int i = 4; i >= 0; i--) {
            ui(() -> { ((View) get(a, "undoButton")).performClick(); return null; });
            check(now().equals(was.get(i)) && Emu.resumed() == a, "Undo by hand: " + names.get(i));
        }
        check(shown().startsWith("1, 2, Holds still, Left hem, Right hem"), "the pins on the picture are the ones there are (" + shown() + ")");
        shot("2-undone-mixed");
        for (int i = 0; i < 7; i++) ui(() -> { ((View) get(a, "redoButton")).performClick(); return null; });
        check(now().equals(end), "Redo brings all of it back");
        for (int i = 0; i < 7; i++) ui(() -> { ((View) get(a, "undoButton")).performClick(); return null; });
        check(now().equals(was.get(0)), "and Undo takes all of it back again");
    }

    /** The camera's body reading, both shoulders up by this much (as AvatarShoulderTest hands it in). */
    private static float[] reading(float lift) {
        float[] p = new float[33 * 3];
        for (int i = 0; i < 33; i++) { p[i * 3] = 0.5f; p[i * 3 + 1] = 0.5f; p[i * 3 + 2] = 0.9f; }
        float[][] at = {{7, 0.55f, 0.30f}, {8, 0.45f, 0.30f}, {11, 0.72f, 0.62f - lift}, {12, 0.28f, 0.62f - lift}};
        for (float[] q : at) { p[(int) q[0] * 3] = q[1]; p[(int) q[0] * 3 + 1] = q[2]; }
        return p;
    }

    private void perform() throws Exception {
        // the body alone: his own shrug (arms and head) off, breathing and the idle drift off
        ui(() -> {
            a.setSetting("breathe", false, "TEST");
            a.setSetting("idle", false, "TEST");
            call(get(a, "edit"), "apply", "TEST no arm shrug", (cc.joycreator.avatar.ui.RoomEdit.Change) d -> d.json.put("noShrug", true));
            return null;
        });
        say("perform", "avatar_stage", "stage", "perform");
        Emu.sleep(2500);
        FaceCapture[] fc = new FaceCapture[1];
        ui(() -> {
            fc[0] = new FaceCapture(a);
            fc[0].setShouldersOn(true);
            field(a.getClass(), "faceCapture").set(a, fc[0]);
            ((Inputs) get(a, "inputs")).face(true);
            return null;
        });
        Thread feeder = new Thread(() -> {
            for (double t = 0; feeding; t += 0.1) {
                fc[0].onBody(reading(up), 0.75f, t);
                Emu.sleep(100);
            }
        }, "body-readings");
        feeder.start();
        Emu.sleep(3000);
        @SuppressWarnings("unchecked") java.util.Map<String, Object> sig = (java.util.Map<String, Object>) get(a, "lastSignals");
        Bitmap rest = Emu.screen();
        shot("3-rest");
        Emu.sleep(1200);                                                      // (half a sway)
        Bitmap swayed = Emu.screen();
        shot("4-swayed");
        check(apart(rest, swayed) > 0.0005, "the hem sways by itself (" + apart(rest, swayed) + ")");
        up = 0.1f;
        Emu.sleep(2500);
        sig = (java.util.Map<String, Object>) get(a, "lastSignals");
        Object l = sig == null ? null : sig.get("shrugL");
        check(l instanceof Number && ((Number) l).doubleValue() > 0.8, "the camera reads the shoulders for the pins alone (" + l + ")");
        shot("5-shoulders-up");
        check(apart(rest, Emu.screen()) > apart(rest, swayed), "and his body lifts with them (" + apart(rest, Emu.screen()) + ")");
        feeding = false;
        feeder.join(2000);
        ui(() -> { ((Inputs) get(a, "inputs")).face(false); return null; });
    }

    private void roles() throws Exception {
        ai.ask(app, "open pip in set up", "There.", ScriptedAi.calls("avatar_open", new JSONObject().put("name", "built-in pip")),
                ScriptedAi.calls("avatar_stage", new JSONObject().put("stage", "set up")));
        Emu.sleep(2500);
        String start = now();
        String r = say("the torso is something else", "avatar_rig_part", "layer", "Torso", "is", "something else");
        check(ui(() -> byRole(doc().getJSONObject("root"), "torso")) == null && r.contains("something else"), "a layer's part word goes (" + r + ")");
        r = say("the torso is the body", "avatar_rig_part", "layer", "Torso", "is", "the body");
        check(ui(() -> byRole(doc().getJSONObject("root"), "torso")) != null && r.contains("is the torso now"), "and comes, in the person's own word (" + r + ")");
        String on = now();
        r = say("the torso is a spaceship", "avatar_rig_part", "layer", "Torso", "is", "a spaceship");
        check(now().equals(on) && r.contains("It can be"), "a spaceship is refused in words (" + r + ")");
        r = say("undo that", "avatar_undo");
        check(r.contains("Torso is: torso"), "undone by name (" + r + ")");
        say("undo that", "avatar_undo");
        check(now().equals(start), "and Pip is as he came");
        shot("6-pip");
    }
}
