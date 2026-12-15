import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOpsBind;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-8 C-1 against the REAL model classes: a picture-in-picture (Clip on a lane) and a sound clip (AudioClip) cut
 * and trimmed through ItemOpsBind. The pure sums are in ItemOpsTest; this one proves the objects end up right, with
 * their setters' clamps, copies, fades and curves.
 *
 *   bash tools/jvm-harness/run-itemopsbind.sh
 */
public class ItemOpsBindTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.002f; }

    /** A picture-in-picture: source uri stays null, android.jar is compile-only (see ClipInsertUndoTest). */
    static Clip pip(long start, long in, long out, float speed) {
        Clip c = new Clip(null, 60_000);
        c.setLayerId("lane-a");
        c.setInPointMs(in);
        c.setOutPointMs(out);
        c.setSpeedMultiplier(speed);
        c.setOverlayStartMs(start);
        return c;
    }

    static AudioClip sound(long start, long in, long out) {
        AudioClip a = new AudioClip((android.net.Uri) null, 60_000);
        a.setInPointMs(in);
        a.setOutPointMs(out);
        a.setOffsetMs(start);
        return a;
    }

    static String show(Clip c) {
        return "start " + c.getOverlayStartMs() + " in " + c.getInPointMs() + " out " + c.getOutPointMs()
                + " (" + c.getTrimmedDurationMs() + " ms)";
    }

    static String show(AudioClip a) {
        StringBuilder b = new StringBuilder("start " + a.getOffsetMs() + " in " + a.getInPointMs() + " out "
                + a.getOutPointMs() + " keys");
        for (AudioClip.VolumeKeyframe k : a.getVolumeKeyframes()) b.append(" (").append(k.timeMs).append(", ").append(k.volume).append(")");
        return b.toString();
    }

    public static void main(String[] args) {
        // ── the picture-in-picture cut, as the editor did it until 12-15 (control) ──────────────────────────────────
        Clip oldLeft = pip(2000, 1000, 9000, 1f);
        oldLeft.setOutPointMs(4000);                                  // left.setOutPointMs(absSplit)
        Clip oldRight = new Clip(oldLeft, "old-right");               // new Clip(c, id): copied AFTER the cut
        oldRight.setInPointMs(4000);                                  // clamps to out - 1
        oldRight.setOverlayStartMs(5000);
        check("OLD cut on the real Clip leaves a 1 ms right piece (control: this is the bug)",
                oldRight.getTrimmedDurationMs() <= 1, show(oldRight));

        // ── the same cut through ItemOpsBind ────────────────────────────────────────────────────────────────────────
        Clip left = pip(2000, 1000, 9000, 1f);
        left.setMasterFadeInMs(400);
        left.setMasterFadeOutMs(600);
        List<Clip.OpacityKeyframe> op = new ArrayList<>();
        op.add(new Clip.OpacityKeyframe(0, 1f));
        op.add(new Clip.OpacityKeyframe(6000, 0f));                   // fades away over its first 6 s
        left.setOpacityKeyframes(op);
        float opacityAtCutBefore = left.opacityAtClipMs(3000);
        Clip right = ItemOpsBind.cut(left, 5000, "right-id");
        check("cut keeps both pieces", right != null && left.getTrimmedDurationMs() == 3000
                && right.getTrimmedDurationMs() == 5000, show(left) + " | " + (right == null ? "null" : show(right)));
        check("left piece: same start, front of the film", left.getOverlayStartMs() == 2000 && left.getInPointMs() == 1000
                && left.getOutPointMs() == 4000, show(left));
        check("right piece: starts at the playhead, carries on in the film, same lane, its own id",
                right != null && right.getOverlayStartMs() == 5000 && right.getInPointMs() == 4000
                        && right.getOutPointMs() == 9000 && "lane-a".equals(right.getLayerId())
                        && "right-id".equals(right.getId()) && right.isOverlayClip(), right == null ? "null" : show(right));
        check("the film runs on across the cut", right != null
                && right.overlaySourceMsAt(5000) == left.overlaySourceMsAt(4999) + 1,
                right == null ? "null" : left.overlaySourceMsAt(4999) + " then " + right.overlaySourceMsAt(5000));
        check("no fade at the seam: left keeps the fade-in, right keeps the fade-out", right != null
                && left.getMasterFadeInMs() == 400 && left.getMasterFadeOutMs() == 0
                && right.getMasterFadeInMs() == 0 && right.getMasterFadeOutMs() == 600, "");
        check("the opacity curve carries on across the cut instead of starting again", right != null
                && near(right.opacityAtClipMs(0), opacityAtCutBefore) && near(right.opacityAtClipMs(3000), 0f)
                && near(left.opacityAtClipMs(3000), opacityAtCutBefore),
                right == null ? "null" : right.opacityAtClipMs(0) + " want " + opacityAtCutBefore);
        check("a cut outside the clip changes nothing", ItemOpsBind.cut(left, 9000, "x") == null
                && left.getOutPointMs() == 4000, show(left));

        Clip fast = pip(1000, 2000, 20000, 1.5f);
        long whole = fast.getTrimmedDurationMs();
        Clip fastRight = ItemOpsBind.cut(fast, 5007, "fr");
        check("cut at 1.5x: pieces meet and add up to the whole", fastRight != null
                && fast.getTrimmedDurationMs() + fastRight.getTrimmedDurationMs() == whole
                && fastRight.getOverlayStartMs() == fast.getOverlayStartMs() + fast.getTrimmedDurationMs()
                && fast.getOutPointMs() == fastRight.getInPointMs(),
                show(fast) + " | " + (fastRight == null ? "null" : show(fastRight)) + " whole " + whole);

        // ── the picture-in-picture's handles ────────────────────────────────────────────────────────────────────────
        Clip p = pip(2000, 1000, 9000, 1f);
        ItemOpsBind.PipState from = ItemOpsBind.state(p);
        ItemOpsBind.trim(p, from, ItemOps.trimLeftTo(from.window, 3500, 0, ItemOpsBind.MIN_LEN_MS));
        check("front handle: start and source move together, the end stays", p.getOverlayStartMs() == 3500
                && p.getInPointMs() == 2500 && p.getOutPointMs() == 9000
                && p.getOverlayStartMs() + p.getTrimmedDurationMs() == 10000, show(p));
        // a drag sends many moves, each worked out from where the drag began
        ItemOpsBind.trim(p, from, ItemOps.trimLeftTo(from.window, 6000, 0, ItemOpsBind.MIN_LEN_MS));
        ItemOpsBind.trim(p, from, ItemOps.trimLeftTo(from.window, 2500, 0, ItemOpsBind.MIN_LEN_MS));
        check("front handle dragged in and part of the way back", p.getOverlayStartMs() == 2500 && p.getInPointMs() == 1500
                && p.getOutPointMs() == 9000, show(p));
        ItemOpsBind.PipState after = ItemOpsBind.state(p);
        ItemOpsBind.restore(p, from);
        check("undo puts it back exactly", ItemOpsBind.state(p).sameAs(from) && p.getOverlayStartMs() == 2000
                && p.getInPointMs() == 1000 && p.getOutPointMs() == 9000, show(p));
        ItemOpsBind.restore(p, after);
        check("redo puts the trim back exactly", ItemOpsBind.state(p).sameAs(after), show(p));
        ItemOpsBind.PipState f2 = ItemOpsBind.state(p);
        ItemOpsBind.trim(p, f2, ItemOps.trimRightTo(f2.window, 7000, Long.MAX_VALUE, ItemOpsBind.MIN_LEN_MS));
        check("end handle: only the last moment changes", p.getOverlayStartMs() == 2500 && p.getInPointMs() == 1500
                && p.getOutPointMs() == 6000, show(p));

        // ── the sound clip ──────────────────────────────────────────────────────────────────────────────────────────
        AudioClip a = sound(10000, 0, 60000);
        a.setFadeInMs(2000);
        a.setFadeOutMs(3000);
        a.addOrUpdateVolumeKeyframe(29000, 1f);
        a.addOrUpdateVolumeKeyframe(30000, 0.2f);
        a.addOrUpdateVolumeKeyframe(31000, 1f);
        java.util.TreeMap<Long, Float> swing = new java.util.TreeMap<>();
        swing.put(29000L, -1f);                                       // hard left at 29 s, hard right by 31 s
        swing.put(31000L, 1f);
        a.setPanKeys(swing);
        ItemOpsBind.SoundState s0 = ItemOpsBind.state(a);
        ItemOpsBind.trim(a, s0, ItemOps.trimLeftTo(s0.window, 15000, 0, ItemOpsBind.MIN_LEN_MS));
        check("sound front handle: front moves, end stays", a.getOffsetMs() == 15000 && a.getInPointMs() == 5000
                && a.getEndOnTimelineMs() == 70000, show(a));
        check("sound: the dip stays on its sound, fades stay on the edges", a.getFadeInMs() == 2000
                && a.getFadeOutMs() == 3000 && near(a.gainAtClipMs(25000), 0.2f), show(a));
        check("sound: the swing from left to right stays on its sound too", near(a.panAtClipMs(24000), -1f)
                && near(a.panAtClipMs(25000), 0f) && near(a.panAtClipMs(26000), 1f),
                a.panAtClipMs(24000) + " " + a.panAtClipMs(25000) + " " + a.panAtClipMs(26000));
        ItemOpsBind.SoundState s1 = ItemOpsBind.state(a);
        ItemOpsBind.trim(a, s1, ItemOps.trimLeftTo(s1.window, 20000, 0, ItemOpsBind.MIN_LEN_MS));
        check("sound front handle again: the trim holds and goes on from there", a.getOffsetMs() == 20000
                && a.getInPointMs() == 10000 && a.getEndOnTimelineMs() == 70000, show(a));
        ItemOpsBind.SoundState s2 = ItemOpsBind.state(a);
        ItemOpsBind.trim(a, s2, ItemOps.trimRightTo(s2.window, 40000, Long.MAX_VALUE, ItemOpsBind.MIN_LEN_MS));
        check("sound end handle on a trimmed clip lands under the finger, fade-out follows", a.getOffsetMs() == 20000
                && a.getInPointMs() == 10000 && a.getEndOnTimelineMs() == 40000 && a.getFadeOutMs() == 3000, show(a));
        ItemOpsBind.restore(a, s0);
        check("sound: undo puts timing and the volume curve back exactly", ItemOpsBind.state(a).sameAs(s0)
                && a.getOffsetMs() == 10000 && a.getFadeOutMs() == 3000 && near(a.gainAtClipMs(30000), 0.2f)
                && near(a.panAtClipMs(29000), -1f) && near(a.panAtClipMs(31000), 1f), show(a));

        AudioClip[] halves = ItemOpsBind.cut(a, 40500, ItemOpsBind.MIN_LEN_MS);   // inside the dip
        check("sound cut: two new clips, the original untouched", halves != null && ItemOpsBind.state(a).sameAs(s0)
                && !halves[0].getId().equals(a.getId()) && !halves[1].getId().equals(halves[0].getId()), "");
        boolean sameSound = halves != null;
        if (halves != null) {
            for (long t = 10000; t < 70000; t += 250) {
                float whole2 = a.gainAtClipMs(t - 10000);
                float piece = t < 40500 ? halves[0].gainAtClipMs(t - halves[0].getOffsetMs())
                        : halves[1].gainAtClipMs(t - halves[1].getOffsetMs());
                float wholePan = a.panAtClipMs(t - 10000);
                float piecePan = t < 40500 ? halves[0].panAtClipMs(t - halves[0].getOffsetMs())
                        : halves[1].panAtClipMs(t - halves[1].getOffsetMs());
                if (!near(whole2, piece) || !near(wholePan, piecePan)) { sameSound = false; break; }
            }
        }
        check("sound cut: the two pieces meet and together sound as the whole did", sameSound && halves != null
                && halves[0].getEndOnTimelineMs() == 40500 && halves[1].getOffsetMs() == 40500
                && halves[0].getOutPointMs() == halves[1].getInPointMs() && halves[1].getEndOnTimelineMs() == 70000,
                halves == null ? "null" : show(halves[0]) + " | " + show(halves[1]));
        check("sound cut too near an edge is refused", ItemOpsBind.cut(a, 10200, ItemOpsBind.MIN_LEN_MS) == null, "");

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
