import com.fadcam.ui.faditor.pick.FilmRemoval;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.pick.FilmState;
import com.fadcam.ui.faditor.pick.MoveStep;
import com.fadcam.ui.faditor.pick.PickedSet;
import com.fadcam.ui.faditor.pick.PushMove;
import com.fadcam.ui.faditor.pick.SetMove;
import com.fadcam.ui.faditor.pick.Together;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * UX-GRP: the picked set (film clips included), moving it, and the push tab, on the real Timeline and UndoManager in
 * the editor's own undo order. The old group move (film clips dropped out of the set) is the stub these failed on.
 *
 * Run: bash tools/jvm-harness/run-pickmove.sh
 */
public class PickMoveTest {
    static int fails = 0, checks = 0;
    static boolean quiet = false;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
        else if (!quiet) System.out.println("PASS  " + n);
    }

    static void eq(long got, long want, String n) { check(got == want, n + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(String name, long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        c.setDisplayName(name);
        return c;
    }

    static Clip black(String name, long durMs) {
        Clip c = clip(name, durMs);
        c.setImageClip(true);
        return c;
    }

    static final FilmState.GapMaker GAPS = ms -> black("Gap", ms);

    static TextOverlayItem text(long start, long end) {
        TextOverlayItem t = new TextOverlayItem("t", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(start, end);
        return t;
    }

    static AudioClip sound(long start) {
        AudioClip a = new AudioClip(null, 4_000);
        a.setOffsetMs(start);
        return a;
    }

    // ── the project: A 5 s, B 3 s, C 4 s, D 2 s; a title over each of A, B, C; a sound over C ────────────────────
    static Timeline tl;
    static UndoManager um;
    static Clip a, b, c, d;
    static TextOverlayItem onA, onB, onC;
    static AudioClip song;

    static void project() { project("ripple"); }

    static void project(String mode) {
        tl = new Timeline();
        tl.setRippleMode(mode);
        a = clip("A", 5_000); b = clip("B", 3_000); c = clip("C", 4_000); d = clip("D", 2_000);
        for (Clip x : new Clip[]{a, b, c, d}) tl.addClip(x);
        onA = text(1_000, 2_000); onB = text(5_500, 6_500); onC = text(9_000, 10_000);
        for (TextOverlayItem t : new TextOverlayItem[]{onA, onB, onC}) {
            tl.addTextOverlay(t);
            tl.attachOverlayToHostUnderStart(t);
        }
        song = sound(8_500);
        tl.addAudioClip(song);
        manager();
    }

    static void manager() {
        final Timeline t = tl;
        um = new UndoManager();
        um.setPositionKeeper(new UndoManager.PositionKeeper() {
            public Object capturePositions() { return RiderPositions.capture(t); }
            public void restorePositions(Object p) { ((RiderPositions) p).restore(t); }
        });
        um.resetBaseline();
    }

    /** The editor's order: record the one step, then the next tick takes the new baseline. */
    static void record(MoveStep s) {
        if (s == null) return;
        um.recordAction(new EditActions.LambdaAction("move", s::redo, s::undo));
        um.resetBaseline();
    }

    static void undo() {
        Map<String, Long> x = tl.beginStructural();
        um.undo();
        tl.endStructural(x);
        um.applyPendingPositionRestore();
    }

    static void redo() {
        Map<String, Long> x = tl.beginStructural();
        um.redo();
        tl.endStructural(x);
        um.applyPendingPositionRestore();
    }

    static String film() {
        StringBuilder s = new StringBuilder();
        for (Clip x : tl.getClips()) {
            if (s.length() > 0) s.append(' ');
            s.append(x.getDisplayName());
            if (x.isImageClip()) s.append(x.getTrimmedDurationMs());
        }
        return s.toString();
    }

    /** Everything that must come back: film, transitions, every layer. */
    static String all() {
        StringBuilder s = new StringBuilder(film());
        for (Transition t : tl.getTransitions()) s.append(" x").append(t.clipIndex).append(':').append(t.durationMs);
        for (TextOverlayItem t : tl.getTextOverlays()) {
            s.append(" t").append(t.getStartMs()).append('-').append(t.getEndMs()).append('@').append(t.getHostOffsetMs());
        }
        for (AudioClip x : tl.getAudioClips()) s.append(" s").append(x.getOffsetMs());
        for (Clip x : tl.getOverlayClips()) s.append(" p").append(x.getOverlayStartMs());
        for (AdjustmentLayer x : tl.getAdjustmentLayers()) s.append(" g").append(x.getStartMs()).append('+').append(x.getDurationMs());
        return s.toString();
    }

    static SetMove set(String... ids) { return new SetMove(tl, Arrays.asList(ids), GAPS); }

    static void film(String want, String n) { check(want.equals(film()), n + "  (got " + film() + ", want " + want + ")"); }

    static void oneUndo(String before, String n) {
        String after = all();
        undo();
        check(before.equals(all()), n + ": one Undo puts everything back" + (before.equals(all()) ? "" : "\n   was " + before + "\n   now " + all()));
        redo();
        check(after.equals(all()), n + ": Redo does it again" + (after.equals(all()) ? "" : "\n   was " + after + "\n   now " + all()));
        undo();
    }

    static List<String> ids(Clip... cs) {
        List<String> l = new ArrayList<>();
        for (Clip x : cs) l.add(x.getId());
        return l;
    }

    /** The line that says where a picked clip goes in: on the film as it still is, at the edge the clip leads with. */
    static void seamLine() {
        project();
        SetMove m = new SetMove(tl, ids(a), GAPS);
        eq(m.landingSeamMs(3_000), 8_000, "A one clip later goes in after B: the line is at 8 s");
        eq(m.landingSeamMs(0), -1, "no line while it would stay");
        eq(new SetMove(tl, ids(c), GAPS).landingSeamMs(-3_000), 5_000, "C one clip earlier goes in before B: 5 s");
        eq(new SetMove(tl, ids(b, c), GAPS).landingSeamMs(2_000), 14_000, "B and C after D: the end of the film");
        eq(new SetMove(tl, Arrays.asList(onA.getId()), GAPS).landingSeamMs(2_000), -1, "a title draws no film line");
    }

    /** Several film clips deleted at once: one step, layers with their footage, one Undo. */
    static void removal() {
        project();
        String b4 = all();
        MoveStep s = FilmRemoval.remove(tl, ids(b, d), GAPS);
        check(s != null && film().equals("A C"), "B and D gone, the film closes up: " + film());
        eq(onC.getStartMs(), 6_000, "C's title went with C");
        eq(song.getOffsetMs(), 5_500, "C's sound went with C");
        record(s);
        undo();
        check(all().equals(b4), "one Undo brings both clips and every layer back");
        redo();
        check(film().equals("A C") && onC.getStartMs() == 6_000, "Redo takes them out again");

        project("gap");
        b4 = all();
        s = FilmRemoval.remove(tl, ids(b), GAPS);
        check(film().equals("A Gap3000 C D"), "gap mode leaves black of the same length: " + film());
        eq(onC.getStartMs(), 9_000, "nothing after it moved");
        record(s);
        undo();
        check(all().equals(b4), "one Undo in gap mode");
        check(FilmRemoval.remove(tl, ids(b), null) == null && all().equals(b4), "no black to leave: nothing changes");
        check(!FilmRemoval.leavesFilm(tl, ids(a, b, c, d)), "every clip picked leaves no film");
        check(FilmRemoval.leavesFilm(tl, ids(a, b, c)), "one left is a film");
    }

    static java.util.Set<String> these(String... ids) { return new java.util.LinkedHashSet<>(Arrays.asList(ids)); }

    static void record(Together.Step s) {
        um.recordAction(new EditActions.LambdaAction("together", s::redo, s::undo));
        um.resetBaseline();
    }

    /** UX-GRP-e: kept together. */
    static void together() {
        // joining: nothing moves, one Undo, and a thing is in one group at most
        project();
        String was = all();
        Together.Step j = Together.join(tl, these(onA.getId(), song.getId()));
        check(j != null && j.count == 2 && all().equals(was), "together: joining moves nothing");
        record(j);
        eq(tl.getLinkGroups().size(), 1, "one group");
        check(Together.join(tl, these(onA.getId(), song.getId())) == null, "joining them again is nothing to do");
        Together.Step k = Together.join(tl, these(onA.getId(), onB.getId()));
        record(k);
        eq(k.count, 3, "joining one of a group with another brings the whole group");
        eq(tl.getLinkGroups().size(), 1, "and there is still one group");
        undo();
        check(Together.whole(tl, these(onA.getId())).equals(these(onA.getId(), song.getId())) && all().equals(was), "undo: the first pair again");
        redo();
        eq(Together.whole(tl, these(song.getId())).size(), 3, "redo: the three");

        // one of them moved by its own card in time takes the others along, and nothing drifts
        tl.resyncLinkGroups();
        long s0 = song.getOffsetMs(), b0 = onB.getStartMs();
        tl.moveStartMs("textOverlay", onA.getId(), onA.getStartMs() + 700);
        tl.resyncLinkGroups();
        check(song.getOffsetMs() == s0 + 700 && onB.getStartMs() == b0 + 700, "one moves, all move");

        // picked alone out of the group it moves alone, while it is dragged and after
        um.resetBaseline();
        SetMove m = new SetMove(tl, these(onA.getId()), GAPS);
        m.preview(400); tl.resyncLinkGroups();
        eq(song.getOffsetMs(), s0 + 700, "one picked out of the group: the others stay while it is dragged");
        record(m.commit(400)); tl.resyncLinkGroups();
        check(song.getOffsetMs() == s0 + 700 && onA.getStartMs() == 2_100, "and when it is dropped");
        undo(); tl.resyncLinkGroups();
        check(song.getOffsetMs() == s0 + 700 && onA.getStartMs() == 1_700, "undo puts only it back");

        // open (tapped again to work on it): its drawer moves only it
        tl.setOpenLinkGroup(Together.of(tl, onA.getId()).id);
        tl.moveStartMs("textOverlay", onA.getId(), 1_000); tl.resyncLinkGroups();
        eq(song.getOffsetMs(), s0 + 700, "an opened thing moves alone");
        tl.setOpenLinkGroup(null); tl.resyncLinkGroups();
        eq(song.getOffsetMs(), s0 + 700, "and stepping out moves nothing");

        // taking out and freeing
        um.resetBaseline();
        was = all();
        Together.Step out = Together.takeOut(tl, these(onB.getId()));
        record(out);
        check(Together.of(tl, onB.getId()) == null && Together.of(tl, onA.getId()) != null && all().equals(was), "take out: one goes, nothing moves");
        record(Together.apart(tl, Together.of(tl, onA.getId())));
        check(tl.getLinkGroups().isEmpty() && all().equals(was), "apart: free, nothing moves");
        undo();
        eq(Together.whole(tl, these(onA.getId())).size(), 2, "undo: together again");
        undo();
        eq(Together.whole(tl, these(onA.getId())).size(), 3, "undo: and the one taken out");

        // deleted and brought back: still in its group
        tl.removeTextOverlay(onB); tl.resyncLinkGroups();
        eq(Together.whole(tl, these(onA.getId())).size(), 2, "a deleted thing is not in the group");
        tl.addTextOverlay(onB); tl.resyncLinkGroups();
        eq(Together.whole(tl, these(onA.getId())).size(), 3, "Undo of the delete: it is back in it");

        // with a film clip: the sound over C kept with A goes with A, not with C
        project();
        record(Together.join(tl, these(a.getId(), song.getId())));
        tl.resyncLinkGroups();
        long gap = song.getOffsetMs() - tl.getClipStartMs(tl.indexOfClip(a));
        Map<String, Long> x = tl.beginStructural();
        tl.addClip(0, clip("Z", 2_500));
        tl.endStructural(x); tl.resyncLinkGroups();
        eq(song.getOffsetMs() - tl.getClipStartMs(tl.indexOfClip(a)), gap, "an insert before the film clip: the sound goes exactly as far");
        tl.resyncLinkGroups(); tl.resyncLinkGroups();
        eq(song.getOffsetMs() - tl.getClipStartMs(tl.indexOfClip(a)), gap, "and stays there");
        long start = tl.getClipStartMs(tl.indexOfClip(a));
        x = tl.beginStructural();
        tl.addClip(2, clip("Y", 1_000));                       // after A, before C
        tl.endStructural(x); tl.resyncLinkGroups();
        eq(song.getOffsetMs(), start + gap, "an insert after it: neither moves");

        // the push tab: a film clip decides for its group
        project();
        record(Together.join(tl, these(a.getId(), song.getId())));
        was = all();
        PushMove p = new PushMove(tl, tl.getClipStartMs(1), GAPS);
        record(p.commit(2_000));
        eq(song.getOffsetMs(), 8_500, "push after A: what is kept with A stays with A");
        undo(); check(all().equals(was), "push: one Undo");
        project();
        record(Together.join(tl, these(c.getId(), onA.getId())));
        record(new PushMove(tl, tl.getClipStartMs(1), GAPS).commit(2_000));
        eq(onA.getStartMs(), 3_000, "push: what is kept with C goes with C");

        // the stitch: open, the sound keeps its own time; closed, it goes with the clip above it
        project();
        song.setFreeOfFilm(true);
        x = tl.beginStructural();
        tl.addClip(0, clip("Z", 2_500));
        tl.endStructural(x);
        eq(song.getOffsetMs(), 8_500, "stitch open: an insert before it does not move the sound");
        song.setFreeOfFilm(false);
        x = tl.beginStructural();
        tl.removeClip(0);
        tl.endStructural(x);
        eq(song.getOffsetMs(), 6_000, "stitch closed: it goes with the film again");
        check(new AudioClip(song).isFreeOfFilm() == song.isFreeOfFilm(), "a copy keeps its stitch");

        // cut one of a group in two: the pieces stay in it, and nothing moves
        project();
        Together.join(tl, these(b.getId(), onB.getId(), song.getId()));
        String uncut = onB.getStartMs() + " " + song.getOffsetMs();
        int cutAt = tl.splitAt(1, b.getInPointMs() + 1_500);
        tl.resyncLinkGroups();
        java.util.Set<String> after = Together.whole(tl, these(onB.getId()));
        check(after.size() == 4 && after.contains(tl.getClip(cutAt).getId()) && after.contains(tl.getClip(cutAt + 1).getId()),
                "a film clip cut in two: both pieces, the title and the sound are together (" + after.size() + ")");
        check((onB.getStartMs() + " " + song.getOffsetMs()).equals(uncut), "and the cut moves nothing");
        project();
        Together.join(tl, these(onC.getId(), song.getId()));
        AudioClip[] half = com.fadcam.ui.faditor.model.ItemOpsBind.cut(song, song.getOffsetMs() + 600, 100);
        com.fadcam.ui.faditor.undo.EditActions.SplitAudioClipAction cutSong =
                new com.fadcam.ui.faditor.undo.EditActions.SplitAudioClipAction(tl, 0, song, half[0], half[1]);
        cutSong.execute(); tl.resyncLinkGroups();
        eq(Together.whole(tl, these(onC.getId())).size(), 3, "a sound cut in two: both pieces are with the title");
        cutSong.undo(); tl.resyncLinkGroups();
        check(Together.whole(tl, these(onC.getId())).equals(these(onC.getId(), song.getId())), "undo: the title and the whole sound");
        cutSong.execute(); tl.resyncLinkGroups();
        eq(Together.whole(tl, these(onC.getId())).size(), 3, "redo: the pieces again");

        // an old project's timing link is the same thing; a "follow" link is not
        project();
        com.fadcam.ui.faditor.layers.LinkGroup old = new com.fadcam.ui.faditor.layers.LinkGroup("old");
        old.properties.add(com.fadcam.ui.faditor.layers.LinkedProperty.TIME);
        com.fadcam.ui.faditor.layers.LinkMember m1 =
                new com.fadcam.ui.faditor.layers.LinkMember("textOverlay", onA.getId(), false);
        old.members.add(m1);
        old.members.add(new com.fadcam.ui.faditor.layers.LinkMember("audioClip", song.getId(), false));
        tl.addLinkGroup(old);
        check(Together.of(tl, song.getId()) == old, "an old timing link opens as Together");
        m1.isHost = true;
        check(Together.of(tl, song.getId()) == null, "a follow link stays a follow link");

        // the taps
        PickedSet q = new PickedSet();
        String[] opened = {null};
        java.util.Set<String> pair = these("t", "s");
        q.keepTogether(id -> pair.contains(id) ? pair : java.util.Collections.singleton(id), id -> opened[0] = id);
        q.startWith("t");
        check(q.size() == 2, "a hold on one of a group picks the group");
        q.tap("t");
        check(q.size() == 1 && q.contains("t"), "tap again: that one");
        q.tap("s"); check(q.size() == 2, "a tap on another adds it");
        q.tap("s"); q.tap("s");
        check(!q.isPicking() && "s".equals(opened[0]), "tapped once more, the one is opened");
        q.startWith("x"); q.tap("t");
        check(q.size() == 3, "beside something else a tap takes the whole group");
        q.tap("s");
        check(q.size() == 1 && q.contains("x"), "and a second lets the whole group go");
        q.addAll(these("s"));
        check(q.size() == 3, "a sweep over one takes the group");
        q.tap(null);
        check(!q.isPicking(), "an empty spot steps out");
    }

    public static void main(String[] args) {
        together();
        seamLine();
        removal();
        // ── the set itself ─────────────────────────────────────────────────────────────────────────────────────
        PickedSet p = new PickedSet();
        int[] told = {0};
        p.listen(x -> told[0]++);
        p.startWith("one");
        check(p.isPicking() && p.contains("one"), "a hold starts picking with that object in the set");
        p.toggle("two"); p.toggle("one");
        check(p.size() == 1 && p.contains("two"), "a second tap lets go of an object");
        p.setPicking(false);
        check(p.isEmpty() && told[0] == 4, "leaving empties the set, and every change is told once");
        p.replaceAll(new ArrayList<>());
        eq(told[0], 4, "no change, nothing told");

        // no mode to leave (12-23): a tap on an empty spot, or on the last one picked, ends it
        p.startWith("one");
        p.tap("two");
        check(p.size() == 2, "a tap picks one more");
        p.addAll(java.util.Arrays.asList("two", "three"));
        check(p.size() == 3 && p.contains("two"), "a sweep adds, and never lets go of one");
        p.tap("two"); p.tap("three");
        check(p.isPicking() && p.size() == 1, "taps let go one by one");
        p.tap("one");
        check(!p.isPicking(), "letting go of the last one ends picking");
        p.startWith("one"); p.tap(null);
        check(!p.isPicking() && p.isEmpty(), "a tap on an empty spot ends picking");
        p.setStays(true);
        p.startWith("one"); p.tap(null);
        check(p.isPicking() && p.isEmpty(), "with hold opening the drawer, picking stays on until Done");
        p.setStays(false); p.setPicking(false);

        // After picks what the push tab moves
        project();
        java.util.Set<String> after = PushMove.idsFrom(tl, tl.getClipStartMs(1));
        check(after.contains(tl.getClip(1).getId()) && !after.contains(tl.getClip(0).getId()), "After: film clips from the playhead on");
        check(PushMove.idsFrom(tl, tl.getTotalDurationMs() + 60_000L).isEmpty(), "After: nothing past the end");

        // ── a set of layers only: as today ─────────────────────────────────────────────────────────────────────
        project();
        String was = all();
        SetMove m = set(onA.getId(), song.getId());
        check(!m.movesFilm(), "layers only: the film stays");
        eq(m.landing(-3_000), -1_000, "layers only: the set stops together at 0");
        record(m.commit(700));
        eq(onA.getStartMs(), 1_700, "layers only: the title slid 0.7 s");
        eq(song.getOffsetMs(), 9_200, "layers only: the sound slid 0.7 s");
        oneUndo(was, "layers only");

        // ── one film clip hops along the film, its title with it ───────────────────────────────────────────────
        project();
        was = all();
        m = set(b.getId(), onB.getId());
        check(m.movesFilm() && !m.isEmpty(), "a film clip is part of the set");
        eq(m.landing(1_000), 0, "film: a small drag lands back in its own place");
        eq(m.landing(3_500), 4_000, "film: B lands after C, 4 s later");
        m.preview(3_500);
        check(was.equals(all()), "film: nothing moves until the finger lifts");
        record(m.commit(3_500));
        film("A C B D", "film: B moved past C");
        eq(onB.getStartMs(), 9_500, "film: B's title went with it");
        eq(onC.getStartMs(), 6_000, "film: C's title, not picked, stayed on C");
        eq(song.getOffsetMs(), 5_500, "film: C's sound stayed on C");
        eq(onA.getStartMs(), 1_000, "film: A's title did not move");
        oneUndo(was, "film clip and title");

        // ── two film clips that are apart keep what is between them ────────────────────────────────────────────
        project();
        was = all();
        m = set(a.getId(), c.getId(), onA.getId(), onC.getId());
        record(m.commit(2_600));
        film("B A D C", "two clips apart: each hops one clip");
        eq(onA.getStartMs() - tl.getClipStartMs(1), 1_000, "two clips apart: A's title still 1 s into A");
        eq(onC.getStartMs() - tl.getClipStartMs(3), 1_000, "two clips apart: C's title still 1 s into C");
        oneUndo(was, "two clips apart");

        // ── the first clip cannot go before the start; the end block opens a gap ────────────────────────────────
        project();
        was = all();
        m = set(a.getId());
        eq(m.landing(-9_000), 0, "the first clip has nowhere to go to the left");
        check(m.commit(-9_000) == null && was.equals(all()), "nothing moved, nothing recorded");
        m = set(d.getId());
        eq(m.landing(1_500), 1_500, "the last clip slides right freely");
        record(m.commit(1_500));
        film("A B C Gap1500 D", "the last clip leaves a gap before it");
        SetMove back = set(d.getId());
        eq(back.landing(-700), -700, "and slides back inside the gap");
        MoveStep half = back.commit(-700);
        film("A B C Gap800 D", "the gap is shorter by as much");
        half.undo();
        film("A B C Gap1500 D", "undo of that alone");
        oneUndo(was, "the end block");

        // ── everything picked: the whole film slides ───────────────────────────────────────────────────────────
        project();
        was = all();
        m = set(a.getId(), b.getId(), c.getId(), d.getId(), onA.getId(), onB.getId(), onC.getId(), song.getId());
        record(m.commit(2_000));
        film("Gap2000 A B C D", "everything: black opens at the start");
        eq(onA.getStartMs(), 3_000, "everything: A's title with A");
        eq(song.getOffsetMs(), 10_500, "everything: the sound with C");
        oneUndo(was, "everything");

        // ── inside a gap a clip moves freely and nothing after it does ─────────────────────────────────────────
        project();
        tl.addClip(1, black("Gap", 2_000));
        manager();
        was = all();
        m = set(b.getId());
        record(m.commit(-600));
        film("A Gap1400 B Gap600 C D", "in a gap: B slid left, C stayed where it was");
        eq(tl.getClipStartMs(tl.indexOfClip(c)), 10_000, "in a gap: C's start is unchanged");
        oneUndo(was, "in a gap");

        // ── the user's own black clip is content ───────────────────────────────────────────────────────────────
        project();
        tl.addClip(black("Blank", 1_500));
        Clip e = clip("E", 2_000);
        tl.addClip(e);
        m = set(e.getId());
        m.commit(-500);
        film("A B C D Blank1500 E", "a black clip the user placed is never shortened");

        // ── the editor's own black tail stays last ─────────────────────────────────────────────────────────────
        project();
        tl.addClip(black(SpineTail.AUTO_BLANK_NAME, 3_000));
        m = set(c.getId());
        m.commit(2_000);
        check(film().startsWith("A B D C") && film().endsWith("(auto)3000"), "the automatic black stays at the end  (got " + film() + ")");

        // ── transitions ────────────────────────────────────────────────────────────────────────────────────────
        project();
        tl.setClipsOverlapAtTransitions(true);
        tl.addTransition(new Transition(Transition.Type.values()[0], 400, 0));
        tl.addTransition(new Transition(Transition.Type.values()[0], 400, 2));
        manager();
        was = all();
        m = set(c.getId(), d.getId(), onC.getId());
        record(m.commit(-3_000));
        film("A C D B", "transitions: the pair hopped");
        eq(tl.getTransitions().size(), 1, "transitions: the one between two parted clips went");
        eq(tl.getTransitions().get(0).clipIndex, 1, "transitions: the one inside the pair stayed inside it");
        eq(onC.getStartMs() - tl.getClipStartMs(1), 9_000 - (8_000 - 400), "transitions: C's title is over the same moment of C");
        oneUndo(was, "transitions");

        // ── gap mode: unpicked things stay at their time ───────────────────────────────────────────────────────
        project("gap");
        was = all();
        m = set(b.getId(), onB.getId());
        record(m.commit(4_000));
        eq(onB.getStartMs(), 9_500, "gap mode: the picked title goes with B");
        eq(song.getOffsetMs(), 8_500, "gap mode: the sound nobody picked stays");
        oneUndo(was, "gap mode");

        // ── the push tab ───────────────────────────────────────────────────────────────────────────────────────
        project();
        was = all();
        PushMove push = new PushMove(tl, 8_000, GAPS);
        eq(push.firstFilm(), 2, "push at 8 s: C is the first film clip that moves");
        eq(push.landing(-500), 0, "push left with no gap: nothing gives");
        record(push.commit(2_000));
        film("A B Gap2000 C D", "push: a gap opened before C");
        eq(onC.getStartMs(), 11_000, "push: C's title 2 s later");
        eq(song.getOffsetMs(), 10_500, "push: the sound 2 s later");
        eq(onB.getStartMs(), 5_500, "push: B's title stayed");
        PushMove pull = new PushMove(tl, 8_000, GAPS);
        eq(pull.landing(-9_000), -2_000, "pull back: stops at the clip before");
        MoveStep closed = pull.commit(-9_000);
        film("A B C D", "pull back: the gap is gone");
        eq(song.getOffsetMs(), 8_500, "pull back: the sound is home");
        closed.undo();
        film("A B Gap2000 C D", "undo of the pull");
        pull = new PushMove(tl, 8_000, GAPS);
        closed = pull.commit(1_000);
        film("A B Gap3000 C D", "push again: the same gap grows, no second one");
        closed.undo();
        oneUndo(was, "push");

        // in the middle of a clip: the clip under the playhead stays whole, what starts after it moves
        project();
        TextOverlayItem late = text(6_800, 7_500);
        tl.addTextOverlay(late);
        manager();
        was = all();
        push = new PushMove(tl, 6_600, GAPS);
        record(push.commit(1_000));
        film("A B Gap1000 C D", "push inside B: B stays whole, the gap is after it");
        eq(late.getStartMs(), 7_800, "push inside B: a title that starts after the playhead moves");
        eq(onB.getStartMs(), 5_500, "push inside B: one that started before stays");
        eq(onB.getEndMs(), 6_500, "push inside B: and is not stretched");
        oneUndo(was, "push inside a clip");

        // past the last film clip: only layers and sounds
        project();
        TextOverlayItem far = text(13_500, 14_500);
        tl.addTextOverlay(far);
        manager();
        was = all();
        push = new PushMove(tl, 13_000, GAPS);
        eq(push.firstFilm(), -1, "push after the last clip started: no film clip moves");
        record(push.commit(2_500));
        film("A B C D", "push after the last clip: the film is as it was");
        eq(far.getStartMs(), 16_000, "push after the last clip: the title moved");
        PushMove p2 = new PushMove(tl, 13_000, GAPS);
        eq(p2.landing(-90_000), -(16_000 - 10_000), "pull: stops at what is before it on its lane");
        oneUndo(was, "push layers only");

        // with a transition where the gap opens, in gap mode
        project("gap");
        tl.setClipsOverlapAtTransitions(true);
        tl.addTransition(new Transition(Transition.Type.values()[0], 600, 1));
        song.setOffsetMs(7_900);
        manager();
        was = all();
        push = new PushMove(tl, 7_400, GAPS);
        record(push.commit(2_000));
        eq(tl.getTransitions().size(), 0, "push: the transition where the gap opened went");
        eq(tl.getClipStartMs(tl.indexOfClip(c)), 9_400, "push: C is exactly 2 s later, the blend's length counted");
        eq(song.getOffsetMs(), 9_900, "push in gap mode: the sound still goes");
        oneUndo(was, "push over a transition");

        // the user's black clip is content
        project();
        tl.addClip(2, black("Blank", 1_500));
        push = new PushMove(tl, 8_000, GAPS);
        eq(push.landing(-900), 0, "pull: a black clip the user placed does not shrink");

        // ── 40 objects, 2,000 random moves and pushes: Undo always puts all of it back ─────────────────────────
        quiet = true;
        Random r = new Random(7);
        int moved = 0;
        for (int round = 0; round < 40; round++) {
            project(round % 2 == 0 ? "ripple" : "gap");
            tl.setClipsOverlapAtTransitions(round % 3 == 0);
            for (int i = 0; i < 8; i++) tl.addClip(clip("K" + i, 1_000 + r.nextInt(5_000)));
            if (round % 3 == 0) tl.addTransition(new Transition(Transition.Type.values()[0], 300, r.nextInt(9)));
            for (int i = 0; i < 24; i++) {
                long s = r.nextInt(30_000);
                TextOverlayItem t = text(s, s + 500 + r.nextInt(3_000));
                tl.addTextOverlay(t);
                if (r.nextBoolean()) tl.attachOverlayToHostUnderStart(t);
            }
            for (int i = 0; round >= 20 && i < 4; i++) {      // some of them kept together, film clips too
                List<TextOverlayItem> ts = tl.getTextOverlays();
                java.util.Set<String> some = new java.util.LinkedHashSet<>();
                if (r.nextBoolean()) some.add(tl.getClip(r.nextInt(tl.getClipCount())).getId());
                for (int k = 0; k < 3; k++) some.add(ts.get(r.nextInt(ts.size())).getId());
                Together.join(tl, some);
            }
            tl.resyncLinkGroups();
            manager();
            for (int i = 0; i < 50; i++) {
                String b4 = all();
                List<String> ids = new ArrayList<>();
                for (Clip x : tl.getClips()) if (r.nextInt(4) == 0) ids.add(x.getId());
                for (TextOverlayItem t : tl.getTextOverlays()) if (r.nextInt(3) == 0) ids.add(t.getId());
                long dd = r.nextInt(24_000) - 12_000;
                long filmBefore = realFilmMs();
                MoveStep s;
                if (r.nextInt(3) == 0) {
                    PushMove q = new PushMove(tl, r.nextInt(30_000), GAPS);
                    long want = q.landing(dd);
                    s = q.commit(dd);
                    check((s == null) == (want == 0), "push does what it said");
                } else {
                    SetMove q = new SetMove(tl, r.nextInt(3) == 0 ? ids : Together.whole(tl, ids), GAPS);
                    s = q.commit(dd);
                }
                check(realFilmMs() == filmBefore, "no film clip was cut or lost");
                if (s == null) { check(b4.equals(all()), "nothing recorded means nothing changed"); continue; }
                moved++;
                record(s);
                String aft = all();
                tl.resyncLinkGroups();
                check(aft.equals(all()), "random " + round + "/" + i + ": the editor's tidy-up after it moves nothing more");
                undo();
                check(b4.equals(all()), "random " + round + "/" + i + ": undo\n   was " + b4 + "\n   now " + all());
                tl.resyncLinkGroups();
                check(b4.equals(all()), "random " + round + "/" + i + ": nor after the undo");
                redo();
                check(aft.equals(all()), "random " + round + "/" + i + ": redo");
            }
        }
        quiet = false;
        check(moved > 600, "the random run really moved things (" + moved + " times)");

        System.out.println((checks - fails) + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    static long realFilmMs() {
        long t = 0;
        for (Clip x : tl.getClips()) if (!"Gap".equals(x.getDisplayName())) t += x.getTrimmedDurationMs();
        return t;
    }
}
