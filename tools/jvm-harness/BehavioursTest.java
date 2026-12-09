import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.perform.Behaviours;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Stick;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.Walker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * P049, the behaviour buttons: what is on offer, what a Laugh and a Wave drive, that a pass being recorded keeps it, that it ends by
 * itself and gives the mood back. Run: bash tools/jvm-harness/run-avatar-behaviours.sh
 */
public class BehavioursTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject topps() throws Exception {
        String s = new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8);
        return CharacterFile.upgrade(new JSONObject(s)).doc;
    }

    static Inputs rig(JSONObject doc, String... buttons) throws Exception {
        Inputs in = new Inputs();
        in.setSettings(doc.getJSONObject("settings"));
        in.setStances(doc);
        in.setButtons(Arrays.asList(buttons));
        return in;
    }

    /** Frames of 1/30 s from {@code *t} (ms) for {@code ms}; returns the last signals. */
    static Map<String, Object> run(Inputs in, long[] t, long ms) {
        Map<String, Object> last = null;
        for (long end = t[0] + ms; t[0] < end; t[0] += 33) last = in.frame(1 / 30.0, t[0]);
        return last;
    }

    static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    static double max(Take tk, String lane) {
        double m = -1e9;
        List<Object> l = tk.ch.get(lane);
        if (l != null) for (Object v : l) if (v instanceof Number) m = Math.max(m, ((Number) v).doubleValue());
        return m;
    }

    public static void main(String[] a) throws Exception {
        JSONObject doc = topps();

        // what is on offer
        ok(Behaviours.available(doc, false).equals(Arrays.asList("laugh")) || Behaviours.waveButton(doc) != null, "a character with no wave button and no travel gets only Laugh");
        ok(Behaviours.available(doc, true).contains("jump"), "a travelling character is offered Jump");
        ok(!Behaviours.available(doc, false).contains("jump"), "a character that cannot jump is not offered a dead Jump");
        JSONObject waver = topps();
        JSONArray ts = waver.optJSONArray("triggers");
        if (ts == null) waver.put("triggers", ts = new JSONArray());
        ts.put(new JSONObject().put("id", "tr_w1").put("name", "Big Wave"));
        ok("tr_w1".equals(Behaviours.waveButton(waver)), "a button whose name says Wave is the wave button");
        ok(Behaviours.available(waver, false).equals(Arrays.asList("wave", "laugh")), "Wave then Laugh, in the room's order");
        ok(Behaviours.waveButton(null) == null, "no character, no wave button");
        Walker w0 = new Walker(doc, new Inputs());
        w0.reset();
        Stick st0 = new Stick(doc, new Inputs(), w0, new Stick.Later() {
            public void after(long t, Runnable r) {}

            public void cancel(Object tag) {}
        });
        java.util.List<String> keys0 = new java.util.ArrayList<>();
        for (Stick.Act a0 : st0.acts()) keys0.add(a0.key);
        ok(Behaviours.canJump(keys0) == w0.travels(), "the jump is offered exactly where the walker travels");
        ok(!Behaviours.canJump((java.util.Collection<String>) null), "no joystick, no jump");

        // a laugh: the mouth opens, the face goes cheery, it ends by itself and the old mood comes back
        Inputs in = rig(doc);
        long[] t = {1000};
        run(in, t, 300);
        double mouth0 = num(in.frame(1 / 30.0, t[0]).get("mouth"));
        ok(mouth0 < 0.05, "before a laugh the mouth is shut (" + mouth0 + ")");
        in.mood("Sad", t[0]);
        run(in, t, 1000);
        in.laugh(t[0]);
        ok(in.laughing(t[0]), "a tap starts a laugh");
        double top = 0, brow = -9;
        for (long end = t[0] + 800; t[0] < end; t[0] += 33) {
            Map<String, Object> s = in.frame(1 / 30.0, t[0]);
            top = Math.max(top, num(s.get("mouth")));
            brow = Math.max(brow, num(s.get("browL")));
        }
        ok(top > 0.5, "the mouth opens wide during a laugh (" + top + ")");
        ok(brow > 0.2, "the brows go up with a cheery face (" + brow + ")");
        run(in, t, Behaviours.LAUGH_MS);
        ok(!in.laughing(t[0]), "a laugh ends by itself");
        Map<String, Object> after = run(in, t, 400);
        ok(num(after.get("mouth")) < 0.05, "the mouth is shut again (" + num(after.get("mouth")) + ")");
        ok("Sad".equals(in.moodName()), "the mood it had before comes back (" + in.moodName() + ")");
        in.laugh(t[0]);
        run(in, t, 300);
        in.laugh(t[0]);
        run(in, t, Behaviours.LAUGH_MS + 200);
        ok("Sad".equals(in.moodName()), "laughing twice in a row still gives back the first mood, not Cheery (" + in.moodName() + ")");

        // recording: a laugh is written into the take's mouth and brow lanes; no laugh writes no mouth
        Inputs quiet = rig(doc);
        long[] tq = {5000};
        quiet.record();
        run(quiet, tq, 2000);
        quiet.recorder.stop();
        Take tkq = quiet.recorder.take();
        ok(tkq != null && max(tkq, "mouth") < 0.05, "a pass without a laugh records no open mouth");
        Inputs rec = rig(doc);
        long[] tr = {5000};
        rec.record();
        run(rec, tr, 2500);                                  // a first, quiet pass: the second one is laid over an existing take (a fresh take writes every lane)
        rec.recorder.stop();
        rec.record();
        run(rec, tr, 300);
        rec.laugh(tr[0]);
        run(rec, tr, 2000);
        rec.recorder.stop();
        Take tk = rec.recorder.take();
        ok(tk != null && max(tk, "mouth") > 0.5, "a laugh during a pass is kept in the take's mouth lane (" + (tk == null ? "no take" : max(tk, "mouth")) + ")");
        ok(tk != null && max(tk, "browL") > 0.2, "and its cheery brows in the brow lane");

        // a wave: the character's own button, on for a moment, written to its lane, then let go
        Inputs wv = rig(waver, "tr_w1");
        long[] tw = {9000};
        wv.record();
        run(wv, tw, 200);
        wv.pulse("tr_w1", tw[0], Behaviours.WAVE_MS);
        ok(wv.isOn("tr_w1") && wv.pulsing("tr_w1"), "a wave turns the button on");
        run(wv, tw, 800);
        ok(wv.isOn("tr_w1"), "it is still on part way through");
        run(wv, tw, Behaviours.WAVE_MS);
        ok(!wv.isOn("tr_w1") && !wv.pulsing("tr_w1"), "it lets go by itself");
        wv.recorder.stop();
        Take tw1 = wv.recorder.take();
        ok(tw1 != null && max(tw1, "g:tr_w1") == 1.0, "the wave is in the take's button lane");

        // let go of everything stops a laugh and a wave
        Inputs lg = rig(waver, "tr_w1");
        long[] tl = {1000};
        lg.laugh(tl[0]);
        lg.pulse("tr_w1", tl[0], Behaviours.WAVE_MS);
        run(lg, tl, 200);
        lg.letGoOfEverything();
        ok(!lg.laughing(tl[0]) && !lg.pulsing("tr_w1") && !lg.isOn("tr_w1"), "Let go of everything stops a laugh and a wave");
        Map<String, Object> ms = run(lg, tl, 300);
        ok(num(ms.get("mouth")) < 0.05, "and the mouth stays shut");

        // the shape of a laugh
        ok(Behaviours.laughMouth(-5) == 0 && Behaviours.laughMouth(Behaviours.LAUGH_MS) == 0, "no laugh before it starts or after it ends");
        ok(Behaviours.laughMouth(Behaviours.LAUGH_MS - 10) < 0.1, "it fades out at the end");
        boolean open = false, shut = false;
        for (long ms2 = 0; ms2 < 800; ms2 += 10) {
            double m = Behaviours.laughMouth(ms2);
            if (m > 0.9) open = true;
            if (m < 0.35) shut = true;
        }
        ok(open && shut, "the mouth goes open and nearly shut, not one held shape");

        System.out.println((fail == 0 ? "PASSED " : "FAILED ") + pass + " checks, " + fail + " failures");
        System.exit(fail == 0 ? 0 : 1);
    }
}
