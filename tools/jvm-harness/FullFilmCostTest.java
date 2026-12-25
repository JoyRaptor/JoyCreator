import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CutJumps;
import com.fadcam.ui.faditor.model.EditBracket;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What Studio asks its film after every edit and on every tick must grow with the film, not with its square: an hour in
 * 300 clips under 20 lanes against a quarter of it. Prints what each question costs in both.
 */
public class FullFilmCostTest {
    static int pass = 0, fail = 0;

    static Timeline film(int clips) {
        Timeline tl = new Timeline();
        long all = clips * 12_000L;
        for (int i = 0; i < clips; i++) {
            Clip c = new Clip(null, 13_000);
            c.setInPointMs(0);
            c.setOutPointMs(12_000);
            tl.addClip(c);
        }
        tl.setClipsOverlapAtTransitions(true);
        for (int i = 0; i < clips - 1; i += 2) tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, i));
        for (int l = 0; l < 14; l++) {
            String id = tl.createLayerTrack(l < 8 ? TrackKind.TEXT : l < 12 ? TrackKind.LAYER : TrackKind.ADJUSTMENT, "L" + l);
            int n = clips / 8;
            for (int i = 0; i < n; i++) {
                long at = all / n * i + 500L * l;
                if (l < 8) {
                    TextOverlayItem o = new TextOverlayItem("t" + i, -1, 0.5f, 0.5f, 0.1f, 0f);
                    o.setTimeRange(at, at + 9000);
                    o.setLayerId(id);
                    tl.addTextOverlay(o);
                    tl.attachOverlayToHostUnderStart(o);
                } else if (l < 12) {
                    Clip c = new Clip(null, 13_000);
                    c.setInPointMs(0);
                    c.setOutPointMs(9000);
                    c.setLayerId(id);
                    c.setOverlayStartMs(at);
                    tl.addOverlayClip(c);
                } else {
                    AdjustmentLayer a = new AdjustmentLayer();
                    a.setLayerId(id);
                    a.setStartMs(at);
                    a.setDurationMs(9000);
                    tl.addAdjustmentLayer(a);
                }
            }
        }
        for (int l = 0; l < 6; l++) for (int i = 0; i < clips / 8; i++) {
            AudioClip s = new AudioClip(null, 20_000);
            s.setLayerId("S" + l);
            s.setOffsetMs(all / (clips / 8) * i + 700L * l);
            tl.addAudioClip(s, false);
        }
        return tl;
    }

    static long sink;

    static Map<String, Runnable> asks(Timeline tl) {
        Map<String, Runnable> m = new LinkedHashMap<>();
        m.put("total length", () -> sink += tl.getTotalDurationMs());
        m.put("every clip's start", () -> sink += tl.captureClipStarts().size());
        m.put("the clip at a moment", () -> sink += PreviewClock.clipAt(tl, tl.getClipCount() * 11_000L));
        m.put("jumps over cut pieces", () -> sink += CutJumps.of(tl).hashCode() & 1);
        m.put("overlaps before clips", () -> sink += tl.overlapBeforeClipMs(tl.getClipCount()));
        m.put("space links", tl::resolveSpaceLinks);
        m.put("visualizers follow", tl::resyncAttachedVisualizers);
        m.put("link groups follow", tl::resyncLinkGroups);
        m.put("link group presets", tl::synthesizeG5PresetLinkGroups);
        m.put("all link groups", () -> { for (LinkGroup g : tl.getAllLinkGroupsView()) sink += g.members.size(); });
        m.put("linked pairs", () -> { java.util.Set<String> s = new java.util.HashSet<>(); tl.addLinkedPairIds(s); sink += s.size(); });
        m.put("visual band", () -> sink += tl.getVisualBand().size());
        m.put("layers", () -> sink += tl.getLayers().size());
        m.put("sound lanes", () -> sink += tl.getAudioTracks().size());
        m.put("caption lanes", () -> sink += tl.getCaptionTracks().size());
        m.put("film lane", () -> sink += tl.getMasterTrack().getItems().size());
        m.put("time map", () -> { TimeMap t = TimeMap.of(tl); for (int i = 0; i < 60; i++) sink += t.editorToFileMs(i * 1000L); });
        m.put("an edit opens and closes", () -> { Map<String, Long> b = tl.beginStructural(); sink += tl.endStructural(b).hashCode() & 1; });
        m.put("timing kept for the check", () -> sink += EditBracket.Timing.capture(tl).hashCode() & 1);
        m.put("text lane rule", () -> sink += tl.enforceNoOverlapTextLanes());
        m.put("video lane rule", () -> sink += tl.enforceNoOverlapVideoLanes());
        m.put("effect lane rule", () -> sink += tl.enforceNoOverlapAdjustmentLanes());
        m.put("sound lane rule", () -> sink += tl.enforceNoOverlapAudioLanes());
        return m;
    }

    /** The middle of nine, in microseconds. */
    static double cost(Runnable r) {
        long until = System.nanoTime() + 60_000_000;
        do r.run(); while (System.nanoTime() < until);           // warm
        double[] t = new double[9];
        for (int i = 0; i < 9; i++) {
            int n = 0;
            long from = System.nanoTime();
            do { r.run(); n++; } while (System.nanoTime() - from < 4_000_000);
            t[i] = (System.nanoTime() - from) / 1000.0 / n;
        }
        java.util.Arrays.sort(t);
        return t[4];
    }

    /** The one-pass answers are the seam-by-seam ones, on films with short clips, two transitions on a cut and strays. */
    static void sameAnswers() {
        java.util.Random dice = new java.util.Random(7);
        int wrong = 0;
        for (int film = 0; film < 400; film++) {
            Timeline tl = new Timeline();
            tl.setClipsOverlapAtTransitions(film % 4 != 0);
            int n = dice.nextInt(9);
            for (int i = 0; i < n; i++) {
                Clip c = new Clip(null, 9000);
                c.setInPointMs(0);
                c.setOutPointMs(200 + dice.nextInt(3000));
                c.setSpeedMultiplier(new float[]{0.5f, 1f, 2f, 7f}[dice.nextInt(4)]);
                tl.addClip(c);
            }
            for (int i = 0; i < dice.nextInt(12); i++) {
                tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, dice.nextInt(2500), dice.nextInt(n + 3) - 1));
            }
            TimeMap map = TimeMap.of(tl);
            long[] starts = tl.clipStarts(), before = tl.overlapsBeforeClips();
            long at = 0, off = 0;
            for (int i = 0; i < n; i++) {
                if (starts[i] != at - off || starts[i] != tl.getClipStartMs(i)) wrong++;
                if (before[i] != off || tl.overlapBeforeClipMs(i) != off) wrong++;
                at += tl.getClipSpanMs(i);
                Transition t = i < n - 1 ? TimeMap.transitionAtSeam(tl, i) : null;
                long eff = t == null ? 0 : TimeMap.effectiveTransitionMs(tl, t, i);
                if (map.seamMs(i) != eff) wrong++;
                if (tl.isClipsOverlapAtTransitions()) off += eff;
            }
            if (before[n] != off || tl.overlapBeforeClipMs(n) != off) wrong++;
        }
        if (wrong == 0) pass++; else fail++;
        System.out.println((wrong == 0 ? "ok  " : "FAIL") + " one pass answers as seam by seam: " + wrong + " wrong");
    }

    public static void main(String[] args) {
        sameAnswers();
        Map<String, Runnable> small = asks(film(80)), big = asks(film(320));
        for (Map.Entry<String, Runnable> e : big.entrySet()) {
            double s = cost(small.get(e.getKey())), b = cost(e.getValue());
            // Four times the film. The square would be 16 times the work; small answers are not worth a rule.
            boolean ok = b < 300 || (b < s * 9 && b < 4000);
            for (int again = 0; !ok && again < 4; again++) {              // a busy PC: the best of a few looks counts
                s = Math.max(s, cost(small.get(e.getKey())));
                b = Math.min(b, cost(e.getValue()));
                ok = b < 300 || (b < s * 9 && b < 4000);
            }
            if (ok) pass++; else fail++;
            System.out.printf(java.util.Locale.US, "%s %-28s %9.1f us -> %9.1f us  x%.1f%n", ok ? "ok  " : "FAIL", e.getKey(), s, b, b / s);
        }
        System.out.println("FullFilmCostTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
