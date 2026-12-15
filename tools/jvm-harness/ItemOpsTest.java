import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOps.Window;

import java.util.Random;

/**
 * STU-8 C-1: one set of cut and trim maths (ItemOps) for a picture-in-picture and a sound clip.
 *
 * The owner's three reports of 12-13, each first shown with the OLD sums (copied here as "old..." so the failure is on
 * record), then with ItemOps:
 *   1. cutting a picture-in-picture threw away everything after the playhead;
 *   2. dragging its front handle took footage off its end;
 *   3. a sound clip's trim did not hold (it slid, and a second trim jumped).
 *
 *   bash tools/jvm-harness/run-itemops.sh
 */
public class ItemOpsTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    static Window pip(long start, long in, long out, float speed, long source) {
        return new Window(start, in, out, speed, source, false);
    }

    static Window sound(long start, long in, long out, long source) {
        return new Window(start, in, out, 1f, source, false);
    }

    /** The source moment shown at timeline time t (Clip.overlaySourceMsAt). */
    static long sourceAt(Window w, long t) {
        return w.inMs + Math.round(Math.max(0L, t - w.startMs) * (double) w.speed);
    }

    // ── the old sums, as they stood on joy-creator 9b79d0cbb ────────────────────────────────────────────────────────

    /** FaditorEditorActivity.splitSelectedLayerItem: the left piece was cut first, the right piece copied from it. */
    static Window[] oldPipCut(Window w, long cutMs) {
        long local = cutMs - w.startMs;
        long absSplit = Math.max(w.inMs, Math.min(w.outMs, w.inMs + Math.round(local * w.speed)));
        long leftOut = absSplit;                                  // left.setOutPointMs(absSplit)
        long rightIn = Math.max(0, Math.min(absSplit, leftOut - 1));  // new Clip(left); right.setInPointMs clamps to out - 1
        return new Window[] {w.at(w.startMs, w.inMs, leftOut), w.at(cutMs, rightIn, leftOut)};
    }

    /** LayerGestureController.applyTrim, overlay clip, left: the start moved, the in-point never did. */
    static Window oldPipLeftTrim(Window w, long target) {
        long rightEdge = w.startMs + (w.outMs - w.inMs);
        long newStart = Math.max(0, Math.min(target, rightEdge - 500));
        long newOut = Math.max(w.inMs + 500, Math.min(w.sourceMs, w.inMs + (rightEdge - newStart)));
        return w.at(newStart, w.inMs, newOut);
    }

    /** LayerGestureController.applyTrim, sound, left: a distance into the clip stored as a place in the file. */
    static Window oldSoundLeftTrim(Window w, long target) {
        long newIn = Math.max(0, Math.min(w.outMs - 500, target - w.startMs));
        return w.at(w.startMs, newIn, w.outMs);
    }

    /** The same, right handle. */
    static Window oldSoundRightTrim(Window w, long target) {
        long newOut = Math.max(w.inMs + 500, Math.min(w.sourceMs, target - w.startMs));
        return w.at(w.startMs, w.inMs, newOut);
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.002f; }

    static String dump(ItemOps.Keys k) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < k.timeMs.length; i++) b.append('(').append(k.timeMs[i]).append(", ").append(k.value[i]).append(") ");
        return b.toString();
    }

    public static void main(String[] args) {
        // ── 1. the cut ──────────────────────────────────────────────────────────────────────────────────────────────
        Window p = pip(2000, 1000, 9000, 1f, 60000);            // on the timeline 2000..10000
        Window[] old = oldPipCut(p, 5000);
        check("OLD cut loses the right piece (control: this is the bug)", old[1].lengthMs() <= 1,
                "right piece " + old[1]);
        Window[] cut = ItemOps.splitAt(p, 5000, 1);
        check("cut keeps both pieces", cut != null && cut[0].lengthMs() == 3000 && cut[1].lengthMs() == 5000,
                cut == null ? "null" : cut[0] + " | " + cut[1]);
        check("cut: left piece is the front of the film", cut != null && cut[0].startMs == 2000 && cut[0].inMs == 1000
                && cut[0].outMs == 4000, "" + (cut == null ? null : cut[0]));
        check("cut: right piece starts at the playhead and carries on", cut != null && cut[1].startMs == 5000
                && cut[1].inMs == 4000 && cut[1].outMs == 9000, "" + (cut == null ? null : cut[1]));
        check("cut outside the object is refused", ItemOps.splitAt(p, 2000, 1) == null
                && ItemOps.splitAt(p, 10000, 1) == null && ItemOps.splitAt(p, 500, 1) == null, "");
        check("cut too near an edge for the shortest piece is refused", ItemOps.splitAt(p, 2300, 500) == null
                && ItemOps.splitAt(p, 9800, 500) == null && ItemOps.splitAt(p, 2500, 500) != null, "");
        for (float sp : new float[] {0.25f, 0.5f, 0.75f, 1.5f, 2f, 3f}) {
            Window q = pip(1000, 2000, 20000, sp, 30000);
            long c = q.startMs + q.lengthMs() / 3 + 7;
            Window[] h = ItemOps.splitAt(q, c, 1);
            boolean ok = h != null && h[0].endMs() == h[1].startMs && h[0].outMs == h[1].inMs
                    && h[0].lengthMs() + h[1].lengthMs() == q.lengthMs() && h[1].endMs() == q.endMs()
                    && Math.abs(h[1].startMs - c) <= Math.ceil(1 / sp) + 1;
            check("cut at " + sp + "x: pieces meet, add up, end where the whole ended", ok,
                    h == null ? "null" : h[0] + " | " + h[1] + " of " + q + " at " + c);
        }

        // ── 2. the picture-in-picture's front handle ────────────────────────────────────────────────────────────────
        Window o = oldPipLeftTrim(p, 3500);
        check("OLD front trim takes footage off the END (control: this is the bug)",
                o.inMs == 1000 && o.outMs == 7500, "" + o);
        Window t = ItemOps.trimLeftTo(p, 3500, 0, 500);
        check("front trim: end stays, source moves with the front",
                t.startMs == 3500 && t.inMs == 2500 && t.outMs == 9000 && t.endMs() == 10000, "" + t);
        check("front trim: what shows at a later moment is unchanged", sourceAt(t, 6000) == sourceAt(p, 6000),
                sourceAt(t, 6000) + " vs " + sourceAt(p, 6000));
        Window back = ItemOps.trimLeftTo(t, 2000, 0, 500);
        check("front trim out again restores it exactly", back.startMs == 2000 && back.inMs == 1000
                && back.outMs == 9000, "" + back);
        Window grown = ItemOps.trimLeftTo(p, 0, 0, 500);
        check("front cannot grow past the source's first moment", grown.startMs == 1000 && grown.inMs == 0
                && grown.endMs() == 10000, "" + grown);
        Window floored = ItemOps.trimLeftTo(p, 0, 1500, 500);
        check("front cannot grow into the neighbour before it", floored.startMs == 1500 && floored.inMs == 500, "" + floored);
        Window notPushed = ItemOps.trimLeftTo(p, 2000, 4000, 500);
        check("a neighbour never pushes the front inward", notPushed.startMs == 2000 && notPushed.inMs == 1000, "" + notPushed);
        Window shortest = ItemOps.trimLeftTo(p, 99999, 0, 500);
        check("front stops at the shortest length", shortest.lengthMs() == 500 && shortest.endMs() == 10000, "" + shortest);
        Window fast = pip(1000, 4000, 12000, 2f, 30000);          // 4000 ms long, ends at 5000
        Window ft = ItemOps.trimLeftTo(fast, 2000, 0, 500);
        check("front trim at 2x counts the speed", ft.startMs == 2000 && ft.inMs == 6000 && ft.endMs() == 5000, "" + ft);
        check("no move is no change", ItemOps.trimLeftTo(p, 2000, 0, 500) == p && ItemOps.trimRightTo(p, 10000,
                Long.MAX_VALUE, 500) == p, "");

        // ── 3. the sound clip ───────────────────────────────────────────────────────────────────────────────────────
        Window s = sound(10000, 0, 60000, 60000);               // on the timeline 10000..70000
        Window os = oldSoundLeftTrim(s, 15000);
        check("OLD sound front trim leaves the front where it was and pulls the END in (control: this is the bug)",
                os.startMs == 10000 && os.endMs() == 65000, "" + os);
        Window os2 = oldSoundLeftTrim(os, 12000);
        check("OLD second touch of the handle un-trims (control: this is the bug)", os2.inMs == 2000, "" + os2);
        Window s1 = ItemOps.trimLeftTo(s, 15000, 0, 500);
        check("sound front trim: front moves, end stays", s1.startMs == 15000 && s1.inMs == 5000 && s1.endMs() == 70000, "" + s1);
        Window s2 = ItemOps.trimLeftTo(s1, 20000, 0, 500);
        check("sound front trim again goes on from there (the trim holds)", s2.startMs == 20000 && s2.inMs == 10000
                && s2.endMs() == 70000, "" + s2);
        check("sound: what plays at a later moment is unchanged", sourceAt(s2, 30000) == sourceAt(s, 30000), "");
        Window orr = oldSoundRightTrim(s1.at(10000, 5000, 60000), 40000);
        check("OLD sound end trim on a trimmed clip lands short by the in-point (control: this is the bug)",
                orr.outMs == 30000 && orr.endMs() == 35000, "" + orr);
        Window s3 = ItemOps.trimRightTo(s2, 40000, Long.MAX_VALUE, 500);
        check("sound end trim on a trimmed clip lands under the finger", s3.startMs == 20000 && s3.inMs == 10000
                && s3.endMs() == 40000 && s3.outMs == 30000, "" + s3);
        Window s4 = ItemOps.trimRightTo(s3, 999999, Long.MAX_VALUE, 500);
        check("end cannot grow past the source", s4.outMs == 60000 && s4.endMs() == 70000, "" + s4);
        Window s5 = ItemOps.trimRightTo(s3, 999999, 50000, 500);
        check("end cannot grow into the neighbour after it", s5.endMs() == 50000, "" + s5);
        Window s6 = ItemOps.trimRightTo(s3, 0, Long.MAX_VALUE, 500);
        check("end stops at the shortest length", s6.lengthMs() == 500 && s6.startMs == 20000, "" + s6);
        Window s7 = ItemOps.trimRightTo(s3, 40000, 30000, 500);
        check("a neighbour never pushes the end inward", s7 == s3, "" + s7);

        // ── a still picture: a length, no place in its source ───────────────────────────────────────────────────────
        Window still = new Window(4000, 0, 5000, 1f, 600000, true);
        Window st = ItemOps.trimLeftTo(still, 6000, 0, 500);
        check("still: front trim shortens it, in-point stays", st.startMs == 6000 && st.inMs == 0 && st.outMs == 3000
                && st.endMs() == 9000, "" + st);
        Window sg = ItemOps.trimLeftTo(still, 1000, 0, 500);
        check("still: front can grow (there is no source to run out of)", sg.startMs == 1000 && sg.endMs() == 9000
                && sg.inMs == 0, "" + sg);
        Window se = ItemOps.trimRightTo(still, 20000, Long.MAX_VALUE, 500);
        check("still: end grows", se.startMs == 4000 && se.endMs() == 20000, "" + se);

        // ── a sound clip's volume curve across a trim and a cut ─────────────────────────────────────────────────────
        // 60 s of sound: 2 s fade-in, a dip around 30 s (keys at 29, 30, 31 s), 3 s fade-out.
        ItemOps.Keys k = new ItemOps.Keys(new long[] {0, 2000, 29000, 30000, 31000, 57000, 60000},
                new float[] {0f, 1f, 1f, 0.2f, 1f, 1f, 0f});
        check("fades are read as the fade handle writes them", ItemOps.fadeInMs(k) == 2000
                && ItemOps.fadeOutMs(k, 60000) == 3000, ItemOps.fadeInMs(k) + " / " + ItemOps.fadeOutMs(k, 60000));
        ItemOps.Keys kf = ItemOps.keysAfterTrim(k, 60000, 5000, 55000);   // 5 s off the front
        check("front trim: the dip stays on its sound (30 s of sound is now 25 s into the clip)",
                near(ItemOps.valueAt(kf, 25000), 0.2f) && near(ItemOps.valueAt(kf, 24000), 1f), dump(kf));
        check("OLD front trim left the keys where they were, so the dip slid 5 s later in the sound (control)",
                near(ItemOps.valueAt(k, 25000), 1f), "");
        check("front trim: fade-in stays on the new front, fade-out on the end", ItemOps.fadeInMs(kf) == 2000
                && ItemOps.fadeOutMs(kf, 55000) == 3000, dump(kf));
        check("OLD front trim lost the fade-out: its keys lay past the shortened end (control)",
                ItemOps.fadeOutMs(k, 55000) == 0, "");
        ItemOps.Keys ke = ItemOps.keysAfterTrim(k, 60000, 0, 40000);      // 20 s off the end
        check("end trim: fade-out moves to the new end, the dip does not move", ItemOps.fadeOutMs(ke, 40000) == 3000
                && near(ItemOps.valueAt(ke, 30000), 0.2f) && ItemOps.fadeInMs(ke) == 2000, dump(ke));
        ItemOps.Keys plain = new ItemOps.Keys(new long[] {29000, 30000, 31000}, new float[] {1f, 0.2f, 1f});
        ItemOps.Keys pt = ItemOps.keysAfterTrim(plain, 60000, 29500, 30500);   // the front lands half way down the dip
        check("no fade on the front: the curve starts at the height it had there (0.6), then goes on down the dip",
                near(ItemOps.valueAt(pt, 0), 0.6f) && near(ItemOps.valueAt(pt, 500), 0.2f) && pt.timeMs[0] == 0, dump(pt));
        boolean noneBefore = true;
        for (long at : pt.timeMs) if (at < 0) noneBefore = false;
        check("no key is left before the clip's start (the project file cannot hold one)", noneBefore, dump(pt));
        ItemOps.Keys pe = ItemOps.keysAfterTrim(plain, 60000, 0, 20000);       // the dip is trimmed off the END
        ItemOps.Keys pb = ItemOps.keysAfterTrim(pe, 20000, 0, 60000);          // and trimmed back out
        check("no fade on the end: a key trimmed off the end comes back when trimmed out again",
                pb.timeMs.length == 3 && pb.timeMs[1] == 30000 && near(pb.value[1], 0.2f), dump(pb));
        ItemOps.Keys low = new ItemOps.Keys(new long[] {0, 3000, 9000}, new float[] {0f, 0.4f, 1f});
        check("a hand-drawn curve that only starts low is not rewritten as a fade", ItemOps.fadeInMs(low) == 0
                && near(ItemOps.valueAt(ItemOps.keysAfterTrim(low, 20000, 1000, 19000), 2000), 0.4f), "");
        check("a very short clip keeps fades at half its length each",
                ItemOps.fadeInMs(ItemOps.keysAfterTrim(k, 60000, 0, 3000)) == 1500
                        && ItemOps.fadeOutMs(ItemOps.keysAfterTrim(k, 60000, 0, 3000), 3000) == 1500, "");
        ItemOps.Keys right = ItemOps.keysAfterCut(k, 30500);             // cut inside the dip
        boolean same = true;
        for (long at = 0; at < 60000; at += 250) {
            float whole = ItemOps.valueAt(k, at);
            float piece = at < 30500 ? ItemOps.valueAt(k, at) : ItemOps.valueAt(right, at - 30500);
            if (!near(whole, piece)) same = false;
        }
        check("cut: the two pieces together sound exactly as the whole did", same, dump(right));
        check("cut: the right piece keeps the fade-out and gains no fade-in", ItemOps.fadeOutMs(right, 29500) == 3000
                && ItemOps.fadeInMs(right) == 0, dump(right));
        check("no keys, no change", ItemOps.keysAfterTrim(new ItemOps.Keys(new long[0], new float[0]), 9, 1, 8).timeMs.length == 0, "");

        // ── 20,000 random objects: the rules hold at any speed ──────────────────────────────────────────────────────
        Random r = new Random(20261215L);
        int bad = 0; String first = "";
        float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1f, 1.25f, 1.5f, 2f, 3f, 4f};
        for (int i = 0; i < 20000; i++) {
            float sp = speeds[r.nextInt(speeds.length)];
            long source = 5000 + r.nextInt(600000);
            long in = r.nextInt((int) (source - 2000));
            long out = in + 1500 + r.nextInt((int) (source - in - 1500));
            long start = r.nextInt(300000);
            Window w = pip(start, in, out, sp, source);
            if (w.lengthMs() < 1200) continue;
            long slack = (long) Math.ceil(1 / sp) + 1;   // a frame of give where lengths are whole ms
            // front
            long target = start - 20000 + r.nextInt(40000 + (int) w.lengthMs());
            long floor = r.nextBoolean() ? 0 : Math.max(0, start - r.nextInt(5000));
            Window a = ItemOps.trimLeftTo(w, target, floor, 500);
            String why = null;
            if (a.endMs() != w.endMs()) why = "front trim moved the end";
            else if (a.outMs != w.outMs) why = "front trim changed the out-point";
            else if (a.inMs < 0 || a.inMs >= a.outMs) why = "front trim left a bad in-point";
            else if (a.startMs < Math.min(floor, start) - slack || a.startMs < 0) why = "front grew past the floor";
            else if (a.lengthMs() < 500 - slack) why = "front trim went under the shortest length";
            else if (Math.abs(sourceAt(a, a.startMs) - sourceAt(w, a.startMs)) > Math.ceil(sp) + 1 && a.startMs >= start)
                why = "front trim changed what shows";
            // end
            long targetEnd = start + r.nextInt((int) w.lengthMs() + 40000);
            long ceil = r.nextBoolean() ? Long.MAX_VALUE : w.endMs() + r.nextInt(5000);
            Window b = ItemOps.trimRightTo(w, targetEnd, ceil, 500);
            if (why == null) {
                if (b.startMs != w.startMs || b.inMs != w.inMs) why = "end trim moved the start or the in-point";
                else if (b.outMs > source) why = "end trim ran past the source";
                else if (b.endMs() > Math.max(ceil, w.endMs())) why = "end grew past the ceiling";
                else if (b.lengthMs() < 500 - slack) why = "end trim went under the shortest length";
                else if (targetEnd >= start + 500 && targetEnd <= Math.min(ceil, start + (long) ((source - in) / sp))
                        && Math.abs(b.endMs() - targetEnd) > slack) why = "end did not land under the finger";
            }
            // cut
            long c = start + 1 + r.nextInt((int) w.lengthMs() - 1);
            Window[] h = ItemOps.splitAt(w, c, 1);
            if (why == null && h != null) {
                if (h[0].endMs() != h[1].startMs) why = "pieces do not meet";
                else if (h[0].outMs != h[1].inMs) why = "pieces skip or repeat source";
                else if (h[0].lengthMs() + h[1].lengthMs() != w.lengthMs()) why = "pieces do not add up";
                else if (h[0].startMs != w.startMs || h[0].inMs != w.inMs || h[1].outMs != w.outMs) why = "outer edges moved";
                else if (Math.abs(h[1].startMs - c) > slack) why = "right piece does not start at the cut";
            }
            if (why == null && h == null && c - start >= slack + 2 && w.endMs() - c >= slack + 2 && sp >= 0.5f)
                why = "a cut well inside the object was refused";
            if (why != null) { bad++; if (first.isEmpty()) first = why + ": " + w + " target " + target + " floor " + floor
                    + " -> " + a + " | end " + targetEnd + " ceil " + ceil + " -> " + b + " | cut " + c; }
        }
        check("20,000 random objects keep every rule", bad == 0, bad + " broke; first: " + first);

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
