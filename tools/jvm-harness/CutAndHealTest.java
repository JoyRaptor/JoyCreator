import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.LayerSplit;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.pick.Copies;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.undo.EditActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Edits that change which clips the film is made of: a transition stays between the two clips it joins, what was struck
 * out stays struck out, a loop is not doubled, titles keep their clip, and Undo and Redo give back exactly what was there.
 */
public class CutAndHealTest {
    static int fails = 0, passes = 0;

    static void check(String n, Object got, Object want) {
        boolean ok = String.valueOf(got).equals(String.valueOf(want));
        System.out.println((ok ? "PASS  " : "FAIL  ") + n + (ok ? "" : ": " + got + ", should be " + want));
        if (ok) passes++; else fails++;
    }

    static Clip clip(String name) {
        Clip c = new Clip((android.net.Uri) null, 20_000L);
        c.setOutPointMs(6000);
        c.setInPointMs(1000);
        c.setDisplayName(name);
        return c;
    }

    static Timeline film(boolean overlap, String... names) {
        Timeline t = new Timeline();
        for (String n : names) t.addClip(clip(n));
        t.setClipsOverlapAtTransitions(overlap);
        return t;
    }

    static void join(Timeline t, int seam, long ms) { t.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, ms, seam)); }

    static TextOverlayItem title(Timeline t, String words, long at) {
        TextOverlayItem o = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, 0.07f, 0f);
        o.setTimeRange(at, at + 500);
        t.addTextOverlay(o);
        t.attachOverlayToHostUnderStart(o);
        return o;
    }

    /** The film in words: every clip with its cuts and loops, the clips each transition joins, whose clip each title is. */
    static String say(Timeline t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.getClipCount(); i++) {
            Clip c = t.getClip(i);
            b.append(c.getDisplayName()).append(c.getInPointMs()).append('-').append(c.getOutPointMs());
            if (c.hasLoopExtension()) b.append("(").append(c.getLoopBeforeMs()).append('+').append(c.getLoopAfterMs()).append(')');
            for (long[] s : c.getRemovedSpans()) b.append(" x").append(s[0]).append('-').append(s[1]);
            b.append(' ');
        }
        b.append('|').append(joined(t)).append(" |");
        for (TextOverlayItem o : t.getTextOverlays()) b.append(' ').append(o.getText()).append('@').append(o.getStartMs()).append('/').append(host(t, o));
        return b.toString();
    }

    static String joined(Timeline t) {
        List<String> out = new ArrayList<>();
        for (Transition x : t.getTransitions()) {
            out.add((x.clipIndex >= 0 && x.clipIndex + 1 < t.getClipCount() ? t.getClip(x.clipIndex).getDisplayName() + t.getClip(x.clipIndex + 1).getDisplayName() : "?") + x.durationMs);
        }
        java.util.Collections.sort(out);
        return out.toString();
    }

    static String host(Timeline t, TextOverlayItem o) {
        for (int i = 0; i < t.getClipCount(); i++) if (t.getClip(i).getId().equals(o.getHostClipId())) return "" + i;
        return "none";
    }

    static long length(Timeline t) { return t.getVideoTrackDurationMs(); }

    public static void main(String[] args) {
        reorder();
        heal();
        loops();
        nearATransition();
        silence();
        copies();
        System.out.println(passes + " pass, " + fails + " fail");
        if (fails > 0) System.exit(1);
    }

    static void reorder() {
        int[][] moves = {{0, 3}, {3, 0}, {1, 2}, {2, 1}, {1, 3}, {0, 1}};
        String[] want = {"[BC200, CD300]", "[AB100, BC200]", "[]", "[]", "[CD300]", "[CD300]"};
        for (int m = 0; m < moves.length; m++) {
            Timeline t = film(true, "A", "B", "C", "D");
            join(t, 0, 100);
            join(t, 1, 200);
            join(t, 2, 300);
            title(t, "late", 16_000);
            String was = say(t);
            String what = "clip " + moves[m][0] + " to " + moves[m][1];
            EditActions.ReorderClipAction a = new EditActions.ReorderClipAction(t, moves[m][0], moves[m][1]);
            t.moveClip(moves[m][0], moves[m][1]);
            check(what + ": a transition stays with its two clips", joined(t), want[m]);
            String now = say(t);
            a.undo();
            check(what + ": Undo", say(t), was);
            a.execute();
            check(what + ": Redo", say(t), now);
            a.undo();
            check(what + ": Undo again", say(t), was);
        }
    }

    static void heal() {
        for (boolean overlap : new boolean[]{false, true}) {
            String w = "heal" + (overlap ? ", overlapping" : "");
            Timeline t = film(overlap, "A", "B", "C");
            join(t, 0, 400);
            join(t, 1, 500);
            t.getClip(1).getRemovedSpans().add(new long[]{1500, 1800});
            t.getClip(1).getRemovedSpans().add(new long[]{3500, 4500});
            t.getClip(1).getRemovedSpans().add(new long[]{5200, 5400});
            title(t, "one", 5200);
            title(t, "two", 8000);
            title(t, "three", 13_500);
            String whole = say(t);
            long len = length(t);
            t.splitAt(1, 4000);
            t.shiftTransitionsAfterSplit(1);
            String cut = say(t);
            check(w + ": the cut keeps the length", length(t), len);
            com.fadcam.ui.faditor.model.HealStep h = new com.fadcam.ui.faditor.model.HealStep(t, 1);
            h.redo();
            check(w + ": as before the cut", say(t), whole);
            h.undo();
            check(w + ": Undo", say(t), cut);
            h.redo();
            check(w + ": Redo", say(t), whole);
            h.undo();
            check(w + ": Undo again", say(t), cut);
        }
        Timeline t = film(false, "A", "B");
        t.getClip(1).setLoopMode(Clip.LOOP_MODE_NORMAL);
        t.getClip(1).setLoopBeforeMs(300);
        t.getClip(1).setLoopAfterMs(700);
        String whole = say(t);
        t.splitAt(1, 3000);
        String cut = say(t);
        com.fadcam.ui.faditor.model.HealStep h = new com.fadcam.ui.faditor.model.HealStep(t, 1);
        h.redo();
        check("heal a looped clip: as before the cut", say(t), whole);
        h.undo();
        check("heal a looped clip: Undo", say(t), cut);
    }

    static void loops() {
        for (int mode : new int[]{Clip.LOOP_MODE_NORMAL, Clip.LOOP_MODE_PING_PONG, Clip.LOOP_MODE_STILL}) {
            Timeline t = film(false, "A", "B");
            Clip a = t.getClip(0);
            a.setLoopMode(mode);
            a.setLoopBeforeMs(400);
            a.setLoopAfterMs(2600);
            long len = length(t);
            t.splitAt(0, 3500);
            check("split of a looped clip " + mode + ": the film is as long as it was", length(t), len);
            check("split of a looped clip " + mode + ": the first half repeats before, the second after",
                    t.getClip(0).getLoopBeforeMs() + "+" + t.getClip(0).getLoopAfterMs() + ", " + t.getClip(1).getLoopBeforeMs() + "+" + t.getClip(1).getLoopAfterMs(),
                    "400+0, 0+2600");
        }
    }

    /** Cut close to a transition, the short piece has less to give it: the film gets longer, and what lies after goes along. */
    static void nearATransition() {
        Timeline t = film(true, "A", "B", "C");
        join(t, 0, 1000);
        TextOverlayItem after = title(t, "after", 11_000);
        long len = length(t), start = t.getClipStartMs(2);
        Map<String, Long> before = t.beginStructural();
        t.splitAt(0, 5700);
        t.shiftTransitionsAfterSplit(0);
        t.endStructural(before);
        check("a cut 300 ms before the end of a clip with a blend of 1000: the blend is shorter, the film longer", length(t) - len, 700);
        check("the title over the last clip goes with it", after.getStartMs() - 11_000, t.getClipStartMs(3) - start);
    }

    static void silence() {
        Timeline t = film(true, "A", "B", "C", "D");
        join(t, 0, 100);
        join(t, 1, 200);
        join(t, 2, 300);
        t.getClip(1).setLoopMode(Clip.LOOP_MODE_NORMAL);
        t.getClip(1).setLoopBeforeMs(250);
        t.getClip(1).setLoopAfterMs(350);
        String was = say(t);
        long len = length(t);
        List<long[]> keep = new ArrayList<>();
        keep.add(new long[]{1000, 2000});
        keep.add(new long[]{2500, 4000});
        keep.add(new long[]{4300, 6000});
        List<Clip> pieces = EditActions.ReplaceClipsAction.pieces(t.getClip(1), keep);
        EditActions.ReplaceClipsAction a = new EditActions.ReplaceClipsAction(t, 1, t.getClip(1), pieces);
        a.execute();
        check("a silence cut: transitions stay with their clips", joined(t), "[AB100, BC200, CD300]");
        check("a silence cut: shorter by the silence and nothing else", len - length(t), 800);
        String cut = say(t);
        a.undo();
        check("a silence cut: Undo", say(t), was);
        a.execute();
        check("a silence cut: Redo", say(t), cut);
        a.undo();
        check("a silence cut: Undo again", say(t), was);
    }

    /** What a copy is: a sound comes after its original, things copied together keep following each other. */
    static void copies() {
        Timeline t = film(true, "A", "B");
        AudioClip song = new AudioClip((android.net.Uri) null, 4000L), after = new AudioClip((android.net.Uri) null, 3000L);
        song.setOffsetMs(1000);
        after.setOffsetMs(20_000);
        t.addAudioClip(song, false);
        t.addAudioClip(after, false);
        song.setLocked(true);
        AudioClip copy = Copies.soundAfter(t, song);
        check("a sound's copy starts where it ends", copy.getOffsetMs(), song.getEndOnTimelineMs());
        check("on its lane, where there is room", copy.getLayerId(), song.getLayerId());
        check("and can be moved", copy.isLocked(), false);
        AudioClip second = Copies.soundAfter(t, song);
        check("with something there, on a lane of its own", !String.valueOf(second.getLayerId()).equals(String.valueOf(song.getLayerId())), true);
        check("four sounds now", t.getAudioClips().size(), 4);

        TextOverlayItem leader = title(t, "leader", 500), follower = title(t, "follower", 500), other = title(t, "other", 500);
        follower.setSpaceLink(SpaceLink.capture(leader, 500, 1.7f));
        follower.getSpaceLink().scale = false;
        follower.getSpaceLink().putSwitch(900, other.getId());
        TextOverlayItem leader2 = leader.copyWithNewId(java.util.UUID.randomUUID().toString()), follower2 = follower.copyWithNewId(java.util.UUID.randomUUID().toString());
        Map<String, String> copyOf = new java.util.HashMap<>();
        copyOf.put(leader.getId(), leader2.getId());
        copyOf.put(follower.getId(), follower2.getId());
        Copies.followEachOther(java.util.Arrays.asList(leader2, follower2), copyOf);
        check("the copy follows the copy", follower2.getSpaceLink().parentId, leader2.getId());
        check("in the same things", follower2.getSpaceLink().scale + " " + follower2.getSpaceLink().position, "false true");
        check("and hands over to the one not copied", follower2.getSpaceLink().switches.get(0).parentId, other.getId());
        check("the original still follows the original", follower.getSpaceLink().parentId, leader.getId());
        t.addTextOverlay(leader2);
        t.addTextOverlay(follower2);
        t.resolveSpaceLinks();
        check("the new leader is found", follower2.getSpaceLink().parentRef == leader2, true);

        TextOverlayItem over = title(t, "over", 4000);          // on A, 5 s long; it runs on into B
        over.setTimeRange(4000, 9000);
        TextOverlayItem rest = LayerSplit.cut(over, 7000, 10_000, "rest");
        t.addSecondHalf(rest);
        check("the second half of a title belongs to the clip it is on", host(t, rest), 1);
        check("the first to its own", host(t, over), 0);
        check("and is where it was cut", rest.getStartMs() + " to " + rest.getEndMs(), "7000 to 9000");

        SpriteOverlayItem[] s = new SpriteOverlayItem[3];
        for (int i = 0; i < 3; i++) t.addSpriteOverlay(s[i] = SpriteOverlayItem.create("sheet"));
        t.removeSpriteOverlay(s[1]);
        t.addSpriteOverlayAt(s[1], 1);
        check("a sprite put back is as far in front as it was", t.getSpriteOverlays().indexOf(s[1]), 1);
    }
}
