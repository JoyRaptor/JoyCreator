import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The hands-on half of performing: the head pad, Hold to talk, moods, blinks, buttons and the Breeze become one record
 * of signals per frame; a pass records only what is driven. Run: bash tools/jvm-harness/run-avatar-take.sh
 */
public class InputsTest {
    static int pass, fail;
    static final double DT = 0.0334;
    static long now;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static Map<String, Object> tick(Inputs in) {
        now += 33;
        return in.frame(DT, now);
    }

    static double lane(Take t, String name, int i) {
        List<Object> l = t.ch.get(name);
        return ((Number) l.get(Math.min(i, l.size() - 1))).doubleValue();
    }

    public static void main(String[] a) throws Exception {
        Inputs in = new Inputs();
        in.setButtons(Arrays.asList("t1", "t2"));

        // live signals
        in.head(0.5, -0.25);
        Map<String, Object> f = tick(in);
        ok(((Number) f.get("turnX")).doubleValue() == 0.5 && ((Number) f.get("turnY")).doubleValue() == -0.25, "the head pad turns the head");
        in.head(9, -9);
        f = tick(in);
        ok(((Number) f.get("turnX")).doubleValue() == 1.0 && ((Number) f.get("turnY")).doubleValue() == -1.0, "the head pad stops at the edge");
        in.releaseHead();
        in.letGoOfEverything();
        f = tick(in);
        ok(((Number) f.get("turnX")).doubleValue() == 0.0, "let go of everything puts the head in the middle");

        in.mood("Angry", now);
        f = tick(in);
        ok(((Number) f.get("lidTilt")).doubleValue() == 1.0 && ((Number) f.get("browL")).doubleValue() == -0.9, "a mood sets the lids and brows");
        ok("Angry".equals(in.moodName()) && in.owners(now).contains("mood"), "a mood is yours for a moment after you touch it");
        in.blinkNow(now);
        f = tick(in);
        ok(((Number) f.get("blinkL")).doubleValue() == 1.0, "a blink closes the eyes");
        for (int i = 0; i < 12; i++) f = tick(in);
        ok(((Number) f.get("blinkL")).doubleValue() == 0.0 && !in.owners(now).contains("blink"), "and opens them again");
        Inputs tk = new Inputs();
        tk.talk(true);
        ok(tk.owners(now).contains("mouth") && tk.owners(now).contains("mood"), "Hold to talk owns the mouth and also the brows and lids (a pass records them)");
        tk.talk(false);
        ok(!tk.owners(now).contains("mood"), "and lets go of the mood when released");
        in.blinkHold(true);
        for (int i = 0; i < 40; i++) f = tick(in);
        ok(in.blinkHeld() && ((Number) f.get("blinkL")).doubleValue() == 1.0, "Hold the blink keeps the eyes shut as long as it is held");
        in.blinkHold(false);
        f = tick(in);
        ok(!in.blinkHeld() && ((Number) f.get("blinkL")).doubleValue() == 0.0, "and letting go opens them");

        // the take strip's lanes: a bar per lane that holds anything; the lanes being written named
        Take lt = new Take();
        lt.n = 30;
        for (String k : new String[]{"turnX", "mouth", "fLx", "g:t1"}) {
            List<Object> l = new java.util.ArrayList<>();
            for (int i = 0; i < ("mouth".equals(k) ? 12 : 30); i++) l.add(0.0);
            lt.ch.put(k, l);
        }
        java.util.Map<String, Integer> ln = cc.joycreator.avatar.perform.TakeLanes.lengths(lt);
        ok(ln.get("head") == 30 && ln.get("mouth") == 12 && ln.get("body") == 30 && ln.get("other") == 30 && ln.get("blink") == null && ln.size() == 4, "the strip has a bar per lane that holds anything: a foot goes in Body and feet, a button in Buttons");
        ok(cc.joycreator.avatar.perform.TakeLanes.writing(new java.util.HashSet<>(Arrays.asList("footL", "head", "wind"))).equals(Arrays.asList("head", "body", "other")), "the lanes being written are named in drawing order");

        in.setButton("t1", true);
        f = tick(in);
        ok(((Number) f.get("g:t1")).doubleValue() == 1.0 && ((Number) f.get("g:t2")).doubleValue() == 0.0, "a button switches on and off");

        in.talk(true);
        boolean opened = false;
        for (int i = 0; i < 20; i++) {
            f = tick(in);
            opened |= ((Number) f.get("mouth")).doubleValue() > 0.2;
        }
        ok(opened && in.owners(now).contains("mouth"), "Hold to talk moves the mouth");
        in.talk(false);
        f = tick(in);
        ok(((Number) f.get("mouth")).doubleValue() == 0.0 && "Neutral".equals(f.get("vis")), "letting go shuts it");

        // life: with the character's settings it is alive by itself; without them the hands are used as they are
        Inputs lf = new Inputs();
        lf.setSettings(new org.json.JSONObject());
        boolean moved = false, blinked = false, shut = true;
        double maxBreath = 0;
        for (int i = 0; i < 400; i++) {
            Map<String, Object> g = lf.frame(DT, now += 33);
            moved |= Math.abs(((Number) g.get("turnX")).doubleValue()) > 0.01;
            blinked |= ((Number) g.get("blinkL")).doubleValue() == 1.0;
            maxBreath = Math.max(maxBreath, Math.abs(lf.breath()));
        }
        ok(moved, "an idle character sways a little by itself");
        ok(blinked, "and blinks by itself");
        ok(maxBreath > 0.9, "and breathes");
        Inputs still = new Inputs();
        still.setSettings(new org.json.JSONObject().put("idle", false).put("blinkAuto", false).put("breathe", false));
        boolean quiet = true;
        for (int i = 0; i < 400; i++) {
            Map<String, Object> g = still.frame(DT, now += 33);
            quiet &= Math.abs(((Number) g.get("turnX")).doubleValue()) < 1e-9 && ((Number) g.get("blinkL")).doubleValue() == 0.0 && still.breath() == 0;
        }
        ok(quiet, "with idle, blinks and breathing off it is perfectly still");

        // the microphone: the mouth follows the voice, and is the mic's while it is on
        Inputs m = new Inputs();
        m.mic(true);
        m.micHeard(0.6, "Oh");
        Map<String, Object> mf = m.frame(DT, now += 33);
        ok(((Number) mf.get("mouth")).doubleValue() == 0.6 && "Oh".equals(mf.get("vis")) && m.owners(now).contains("mouth"), "the microphone drives the mouth");
        m.mic(false);
        mf = m.frame(DT, now += 33);
        ok(((Number) mf.get("mouth")).doubleValue() == 0.0 && !m.owners(now).contains("mouth"), "and lets go when it is switched off");

        // the face camera: head, mouth, brows and blinks are the face's while it is on (the head from where the pad was: the
        // first face seen is "straight ahead", then it turns as far as your head turns, as the pilot's)
        Inputs fc = new Inputs();
        fc.face(true);
        Map<String, Float> seen = new java.util.HashMap<>();
        seen.put("turnX", 0.1f);
        fc.faceSaw(seen);
        fc.frame(DT, now += 33);
        seen = new java.util.HashMap<>();
        seen.put("turnX", 0.5f);
        seen.put("mouth", 0.7f);
        seen.put("vis", 1f);
        seen.put("blinkL", 1f);
        fc.faceSaw(seen);
        Map<String, Object> ff = fc.frame(DT, now += 33);
        ok(Math.abs(((Number) ff.get("turnX")).doubleValue() - 0.4) < 1e-6 && ((Number) ff.get("mouth")).doubleValue() > 0.69 && "Aa".equals(ff.get("vis")) && ((Number) ff.get("blinkL")).doubleValue() == 1.0, "the face drives head, mouth and blinks");
        ok(fc.owners(now).containsAll(Arrays.asList("head", "mouth", "mood", "blink")), "and owns them while it is on");
        fc.face(false);
        ff = fc.frame(DT, now += 33);
        ok(((Number) ff.get("turnX")).doubleValue() == 0.0 && !fc.owners(now).contains("head"), "switching it off lets go");

        // a pass: the first records everything; the second, talking only, leaves the head's lane alone
        Inputs p = new Inputs();
        p.setButtons(Arrays.asList("t1"));
        now = 0;
        p.record();
        for (int i = 0; i < 30; i++) {
            p.head(i / 30.0, 0);
            tick(p);
        }
        p.recorder.stop();
        Take first = p.recorder.take().copy();
        ok(first.n == 30 && first.ch.containsKey("g:t1") && first.ch.containsKey("turnX"), "a first pass keeps every lane, buttons included");
        p.releaseHead();
        p.letGoOfEverything();
        p.record();
        p.talk(true);
        for (int i = 0; i < 30; i++) tick(p);
        p.talk(false);
        p.recorder.stop();
        Take second = p.recorder.take();
        boolean headSame = true;
        for (int i = 0; i < 30; i++) headSame &= lane(second, "turnX", i) == lane(first, "turnX", i);
        ok(headSame, "a second pass of talking only leaves the head's lane as it was");
        boolean mouthWritten = false;
        for (int i = 0; i < 30; i++) mouthWritten |= lane(second, "mouth", i) > 0.2;
        ok(mouthWritten, "and writes the mouth");
        ok(p.recorder.undoPass() && p.recorder.take().sameAs(first), "take back the last pass restores the take");

        // a button pressed during a pass is yours to the end of it
        Inputs q = new Inputs();
        q.setButtons(Arrays.asList("t1"));
        now = 0;
        q.record();
        for (int i = 0; i < 10; i++) tick(q);
        q.setButton("t1", true);
        for (int i = 0; i < 10; i++) tick(q);
        q.recorder.stop();
        ok(lane(q.recorder.take(), "g:t1", 0) == 0.0 && lane(q.recorder.take(), "g:t1", 15) == 1.0, "a button press is recorded on its own lane");
        // walking is recorded: a first pass writes every lane (as the pilot's), a second pass only replaces the body where it is driven
        {
            Inputs b = new Inputs();
            b.setSettings(new org.json.JSONObject().put("idle", false).put("blinkAuto", false).put("breathe", false));
            b.record();
            long t0 = 0;
            for (int i = 0; i < 20; i++) {
                b.body(0, 0, 1, 0, 0, 0, false);                               // a first pass: nobody drives the body
                b.frame(1 / 30.0, t0 += 33);
            }
            b.recorder.stop();
            b.recorder.scrubTo(0);
            b.record();                                                        // a second pass over it
            for (int i = 0; i < 20; i++) {
                b.body(100.0, 0, 1, 0.5, 0, 0, i >= 10);                      // driven from the tenth frame on
                b.frame(1 / 30.0, t0 += 33);
            }
            b.recorder.stop();
            java.util.List<Object> rx = b.recorder.take() == null ? null : b.recorder.take().ch.get("rootX");
            ok(rx != null && rx.size() >= 20 && rx.get(12) instanceof Number && ((Number) rx.get(12)).doubleValue() > 90 && ((Number) rx.get(18)).doubleValue() > 90, "a second pass records where the body walks (rootX)");
            ok(rx != null && rx.get(5) instanceof Number && ((Number) rx.get(5)).doubleValue() < 1, "and leaves the body alone where nobody drove it");
        }
        // a hand first taken in the middle of a pass: the frames before it keep the hand at rest (null), not where the
        // finger put it later (Codex X6 C4: the lane appeared at frame i and frames 0..i-1 were filled with that value)
        {
            Inputs h = new Inputs();
            now = 0;
            h.record();
            for (int i = 0; i < 10; i++) tick(h);
            h.holdHand("L", 40, 50);
            for (int i = 0; i < 10; i++) tick(h);
            h.letGoHand("L");
            h.recorder.stop();
            java.util.List<Object> hx = h.recorder.take() == null ? null : h.recorder.take().ch.get("hLx");
            ok(hx != null && hx.size() >= 20 && hx.get(15) instanceof Number, "a hand taken mid-pass is recorded");
            boolean restBefore = hx != null;
            if (hx != null) for (int i = 0; i < 9; i++) restBefore &= hx.get(i) == null;
            ok(restBefore, "the frames before the hand was taken keep it at rest: " + (hx == null ? null : hx.subList(0, Math.min(10, hx.size()))));
        }
        // the Weather slider is drawn at the wind that is blowing, and Let go calms it
        {
            Inputs w = new Inputs();
            w.breeze(0.6, 0);
            ok(Math.abs(w.windNow() - 0.6) < 1e-9, "the wind now is what the slider last said");
            w.letGoOfEverything();
            ok(w.windNow() == 0, "Let go of everything calms the wind");
        }
        // Turn right round and the extra turn pads (parity row 36)
        {
            Inputs r = new Inputs();
            r.setSettings(new org.json.JSONObject().put("idle", false).put("blinkAuto", false).put("breathe", false));
            now = 0;
            r.spin(0.8, now);
            Map<String, Object> g = null;
            for (int i = 0; i < 40; i++) g = tick(r);
            ok(g.get("spin") instanceof Number && Math.abs(((Number) g.get("spin")).doubleValue() - 0.8) < 0.02, "Turn right round eases to where the slider put it");
            r.spin(2, now);
            ok(r.spinNow() == 1.0, "Turn right round stops at the edge");
            Inputs r2 = new Inputs();
            now = 0;
            r2.spin(0.5, now);
            ok(r2.owners(now + 100).contains("body"), "the slider owns the body while it is being moved");
            ok(!r2.owners(now + 2000).contains("body"), "and lets it go a moment after");
            r.letGoOfEverything();
            for (int i = 0; i < 80; i++) g = tick(r);
            ok(Math.abs(((Number) g.get("spin")).doubleValue()) < 0.02, "Let go of everything turns it back to the front");
            // pads
            Inputs d = new Inputs();
            d.setSettings(new org.json.JSONObject().put("idle", false).put("blinkAuto", false).put("breathe", false));
            d.dial("padB", 0.5, -0.5);
            for (int i = 0; i < 40; i++) g = tick(d);
            ok(g.get("dx:padB") instanceof Number && Math.abs(((Number) g.get("dx:padB")).doubleValue() - 0.5) < 0.02 && Math.abs(((Number) g.get("dy:padB")).doubleValue() + 0.5) < 0.02, "an extra pad turns its own set");
            ok(d.owners(now).contains("head"), "a finger on an extra pad owns the head lane while it is down");
            d.releaseDial("padB");
            ok(!d.owners(now).contains("head"), "and lets it go on lifting");
            ok(d.channels().contains("dx:padB") && d.channels().contains("dy:padB"), "the pad's lanes are in the take's channels");
            d.dial("padB", 9, -9);
            ok(d.dialNow("padB")[0] == 1.0 && d.dialNow("padB")[1] == -1.0, "a pad stops at the edge");
            d.letGoOfEverything();
            for (int i = 0; i < 80; i++) g = tick(d);
            ok(Math.abs(((Number) g.get("dx:padB")).doubleValue()) < 0.02, "Let go of everything centres every pad");
            // a pass records both
            Inputs rec = new Inputs();
            rec.setSettings(new org.json.JSONObject().put("idle", false).put("blinkAuto", false).put("breathe", false));
            now = 0;
            rec.record();
            for (int i = 0; i < 30; i++) {
                rec.spin(i / 30.0, now);
                rec.dial("padB", i / 30.0, 0);
                tick(rec);
            }
            rec.recorder.stop();
            ok(rec.recorder.take().ch.containsKey("spin") && rec.recorder.take().ch.containsKey("dx:padB"), "a pass keeps the spin and the pad's lanes");
            ok(lane(rec.recorder.take(), "spin", 25) > lane(rec.recorder.take(), "spin", 5), "and the spin as it moved");
        }

        // Show-off loop (PARITY 35): the character performs by itself; whatever a finger holds stays the finger's
        {
            Inputs s = new Inputs();
            s.setSettings(new org.json.JSONObject());
            ok(!s.showOff(), "the show-off loop is off until it is switched on");
            double maxTurn = 0, maxSway = 0, maxMouth = 0, maxRoll = 0;
            for (int i = 0; i < 120; i++) {
                Map<String, Object> g = tick(s);
                maxTurn = Math.max(maxTurn, Math.abs(((Number) g.get("turnX")).doubleValue()));
                maxMouth = Math.max(maxMouth, ((Number) g.get("mouth")).doubleValue());
            }
            ok(maxTurn < 0.1 && maxMouth == 0, "with the loop off a still character stays still");
            s.setShowOff(true);
            ok(s.showOff(), "the loop switches on");
            for (int i = 0; i < 120; i++) {
                Map<String, Object> g = tick(s);
                maxTurn = Math.max(maxTurn, Math.abs(((Number) g.get("turnX")).doubleValue()));
                maxSway = Math.max(maxSway, Math.abs(((Number) g.get("sway")).doubleValue()));
                maxRoll = Math.max(maxRoll, Math.abs(((Number) g.get("roll")).doubleValue()));
                maxMouth = Math.max(maxMouth, ((Number) g.get("mouth")).doubleValue());
            }
            ok(maxTurn > 0.5, "the loop looks around by itself");
            ok(maxSway > 0.1 && maxRoll > 0.05, "the loop sways and tilts");
            ok(maxMouth > 0.2, "the loop talks for part of its cycle");
            s.head(0.25, 0.25);
            Map<String, Object> g = null;
            for (int i = 0; i < 60; i++) g = tick(s);
            ok(Math.abs(((Number) g.get("turnX")).doubleValue() - 0.25) < 0.05, "a finger on the head pad beats the loop");
            s.setShowOff(false);
            s.releaseHead();
            s.letGoOfEverything();
            for (int i = 0; i < 90; i++) g = tick(s);
            ok(Math.abs(((Number) g.get("turnX")).doubleValue()) < 0.1 && ((Number) g.get("mouth")).doubleValue() == 0, "switching it off brings the character back to rest");
            s.setShowOff(true);
            s.letGoOfEverything();
            ok(!s.showOff(), "Let go of everything switches the loop off too (as in the pilot)");
        }
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
