import com.fadcam.ui.faditor.compositor.GaplessEligibility;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-cutskip: a player that is late over a cut. Its clock runs on in the clip it was in; the editor had moved its selection on to the
 * next clip by then, measured the old clip's position against the new clip and moved on once more: 2166 became 4000, and a clip's film
 * played under the next one's look.
 *
 * <p>The editor screen's own code runs here (CutSkipHostMaker copies it out) over a player that is late by as much as is asked.
 * After every tick the playhead, the selected clip and the clock of the captions and layers are the player's own moment of the film.
 *
 * <p>Usage: {@code bash tools/jvm-harness/run-cutskip.sh}
 */
public class CutSkipTest {
    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static Clip clip(long in, long out, float speed) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(in);
        c.setOutPointMs(out);
        c.setSpeedMultiplier(speed);
        return c;
    }

    static Clip looped(long out, float speed, int mode, long before, long after) {
        Clip c = clip(0, out, speed);
        c.setLoopMode(mode);
        c.setLoopBeforeMs(before);
        c.setLoopAfterMs(after);
        return c;
    }

    static CutSkipHost host(long late, Clip... clips) {
        Timeline t = new Timeline();
        for (Clip c : clips) t.addClip(c);
        CutSkipHost h = new CutSkipHost();
        h.project = new CutSkipStage.Project(t);
        h.selectedClipId = clips[0].getId();
        h.playerManager.loaded = clips[0].getId();
        h.playerManager.speed = clips[0].getSpeedMultiplier();
        h.playerManager.late = late;
        return h;
    }

    static void tick(CutSkipHost h) {
        Clip c = h.clipUnderPlayhead();
        h.followPlayerPosition(c, c.getSourceDurationMs());
    }

    /** The whole film, a tick every {@code every} ms; what was wrong first, or null. */
    static String play(CutSkipHost h, long every) {
        Timeline t = h.project.getTimeline();
        long end = t.getVideoTrackDurationMs();
        String wrong = null;
        int ticks = 0, bad = 0;
        long was = 0;
        boolean back = false;
        for (long wall = 0; wall < end - 1; wall += every) {
            h.playerManager.run(every);
            tick(h);
            ticks++;
            long film = Math.min(h.playerManager.film(), end), head = h.editorTimeline.head;
            back |= head < was || h.editorTimeline.lowest < was;
            was = h.editorTimeline.lowest = head;
            int due = PreviewClock.clipAt(t, film);
            // A loop's playhead is counted in whole ms twice over: 2 ms of slack
            if (Math.abs(head - film) <= 2 && (h.selectedClipIndex == due || near(t, film)) && Math.abs(h.shownMs - film) <= 3) continue;
            bad++;
            if (wrong == null) wrong = "at film time " + film + " (the player in clip " + (h.playerManager.in + 1) + ") the playhead stands at "
                    + head + ", clip " + (h.selectedClipIndex + 1) + " for " + (due + 1) + ", layers and captions at " + h.shownMs;
        }
        if (wrong == null && back) return "the playhead stepped back";
        return wrong == null ? null : wrong + "; " + bad + " of " + ticks + " ticks";
    }

    /** Within 2 ms of a cut either clip will do. */
    static boolean near(Timeline t, long film) {
        for (int i = 1; i < t.getClipCount(); i++) if (Math.abs(film - t.getClipStartMs(i)) <= 2) return true;
        return false;
    }

    static void plays(String what, long late, long every, Clip... clips) {
        String wrong = play(host(late, clips), every);
        check(what + ": " + wrong, wrong == null);
    }

    public static void main(String[] args) {
        // CONTROL: in time, nothing was ever wrong
        plays("in time", 0, 16, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("48 ms late, as phones are", 48, 16, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));

        // the red run: 166 ms late, 2166 became 4000
        for (long late : new long[]{160, 200, 600, 1555}) {
            plays(late + " ms late over the cut", late, 16, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));
        }
        plays("600 ms late, a tick every 170 ms", 600, 170, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));

        plays("short clips, 300 ms late", 300, 16, clip(0, 400, 1), clip(0, 400, 1), clip(0, 400, 1), clip(0, 400, 1), clip(0, 2000, 1));
        plays("clips shorter than the lateness", 300, 16, clip(0, 1000, 1), clip(0, 100, 1), clip(0, 120, 1), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("into a fast clip", 400, 16, clip(0, 2000, 1), clip(0, 4000, 2), clip(0, 2000, 1));
        plays("out of a fast clip", 400, 16, clip(0, 4000, 2), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("into a slow clip", 400, 16, clip(0, 2000, 1), clip(0, 1000, 0.5f), clip(0, 2000, 1));
        plays("out of a slow clip", 400, 16, clip(0, 1000, 0.5f), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("one recording cut in two", 400, 16, clip(0, 2000, 1), clip(2000, 4000, 1), clip(2600, 5000, 1));
        plays("a long clip after a short one", 400, 16, clip(0, 1000, 1), clip(0, 9000, 1), clip(0, 1000, 1));
        plays("into the last clip", 400, 16, clip(0, 2000, 1), clip(0, 2000, 1));
        plays("into a last clip shorter than the lateness", 400, 16, clip(0, 2000, 1), clip(0, 200, 1));

        // there and back: a loop's backward passes, before the cut and after it
        plays("out of a loop", 400, 16, looped(1000, 1, Clip.LOOP_MODE_NORMAL, 0, 1000), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("into a loop", 400, 16, clip(0, 2000, 1), looped(1000, 1, Clip.LOOP_MODE_NORMAL, 500, 1000), clip(0, 2000, 1));
        plays("into a loop at 2x", 400, 16, clip(0, 2000, 1), looped(2000, 2, Clip.LOOP_MODE_NORMAL, 0, 1000), clip(0, 2000, 1));
        plays("out of there and back", 400, 16, looped(1000, 1, Clip.LOOP_MODE_PING_PONG, 0, 1000), clip(0, 2000, 1), clip(0, 2000, 1));
        plays("into there and back", 400, 16, clip(0, 2000, 1), looped(1000, 1, Clip.LOOP_MODE_PING_PONG, 0, 1000), clip(0, 2000, 1));
        plays("there and back that begins backward, in time", 0, 16, looped(1000, 1, Clip.LOOP_MODE_PING_PONG, 1000, 1000), clip(0, 2000, 1));
        plays("into there and back that begins backward", 400, 16, clip(0, 2000, 1), looped(1000, 1, Clip.LOOP_MODE_PING_PONG, 1000, 1000), clip(0, 2000, 1));

        // The seam is told of once by the player itself, and never of a clip further on
        CutSkipHost late = host(1555, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));
        play(late, 16);
        int highest = 0;
        boolean ordered = true;
        for (int s : late.seams) { ordered &= s >= highest; highest = Math.max(highest, s); }
        check("a late player's looks come in the film's order: " + shortened(late.seams), ordered && late.seams.size() <= 6);

        // WHAT THE FORCING IS FOR: a seam that is never told of
        for (Clip[] film : new Clip[][]{{clip(0, 2000, 1), clip(2000, 4000, 1), clip(4000, 6000, 1)},
                {clip(0, 4000, 2), clip(0, 2000, 1), clip(0, 2000, 1)}}) {
            CutSkipHost never = host(CutSkipStage.Player.NEVER, film);
            String wrong = play(never, 16);
            check("a seam never told of, the playhead goes on: " + wrong, wrong == null);
            check("a seam never told of, each clip gets its own look and sound, once and in order: " + shortened(never.seams),
                    never.seams.equals(List.of(1, 2)));
            check("and the speed stays the playing clip's: " + never.playerManager.speed, never.playerManager.speed == film[0].getSpeedMultiplier());
        }
        CutSkipHost end = host(CutSkipStage.Player.NEVER, clip(0, 2000, 1), clip(0, 2000, 1));
        end.playerManager.run(4600);
        tick(end);
        check("past the film's end the playhead is at its end: " + end.editorTimeline.head, end.editorTimeline.head == 4000 && end.selectedClipIndex == 1);

        // A word struck out of the next clip is not jumped over while the clip before still plays
        Clip struck = clip(0, 4000, 1);
        struck.setRemovedSpans(new ArrayList<>(List.of(new long[]{2100, 3000})));
        CutSkipHost word = host(400, clip(0, 2000, 1), struck);
        while (word.playerManager.film() < 2300) { word.playerManager.run(16); tick(word); }
        check("a struck word further on in the next clip is not jumped to: " + word.playerManager.skippedTo, word.playerManager.skippedTo == -1);

        // Paused while late: the player is brought to the clip under the playhead (STU-pausecut), also after the seam was brought on
        for (long at : new long[]{2100, 2400}) for (boolean known : new boolean[]{true, false}) {
            CutSkipHost p = host(1555, clip(0, 2000, 1), clip(0, 2000, 1), clip(0, 2000, 1));
            p.playerManager.frameKnown = known;
            while (p.playerManager.film() < at) { p.playerManager.run(16); tick(p); }
            p.playerManager.playing = false;
            try { p.restOnPicture(); } catch (StackOverflowError round) { check("paused at film time " + at + ", a drawn frame " + (known ? "known" : "not known") + ": the screen's code goes round for ever", false); continue; }
            check("paused at film time " + at + ", a drawn frame " + (known ? "known" : "not known") + ", the player goes to clip 2, " + (at - 2000) + ": clip " + (p.playerManager.in + 1) + ", "
                    + p.playerManager.brought, p.playerManager.in == 1 && Math.abs(p.playerManager.brought - (at - 2000)) < 20
                    && Math.abs(p.editorTimeline.head - at) < 20);
        }

        // The film has run out (STU-pauseshift): the playhead stands at its end, not where the last tick left it, with the last frame
        for (Clip last : new Clip[]{clip(0, 2000, 1), clip(500, 2500, 2), looped(1000, 1, Clip.LOOP_MODE_PING_PONG, 0, 1000)}) {
            CutSkipHost out = host(0, clip(0, 2000, 1), last);
            long filmEnd = out.project.getTimeline().getVideoTrackDurationMs();
            while (out.playerManager.film() < filmEnd - 150) { out.playerManager.run(48); tick(out); }
            out.playerManager.playing = false;
            out.restAtFilmsEnd();
            check("run out, the playhead stands at " + out.editorTimeline.head + ", the clock at " + out.shownMs + " of " + filmEnd,
                    out.editorTimeline.head == filmEnd && out.shownMs == filmEnd && out.soughtAtHead == 1);
            out.restOnPicture();
            check("a pause there leaves it: " + out.editorTimeline.head, out.editorTimeline.head == filmEnd && out.soughtAtHead == 2);
            check("the effect layers are asked for the last moment there, and nowhere else", out.drawnMoment(filmEnd) == filmEnd - 1
                    && out.drawnMoment(filmEnd - 1) == filmEnd - 1 && out.drawnMoment(filmEnd + 500) == filmEnd + 500 && out.drawnMoment(0) == 0);
        }

        // A transition at a cut: the other player plays it, and nothing is forced there
        Timeline blend = new Timeline();
        blend.addClip(clip(0, 2000, 1));
        blend.addClip(clip(0, 2000, 1));
        blend.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0));
        check("a film with a transition is not the one player's", !GaplessEligibility.eligible(blend, null));
        CutSkipHost b = new CutSkipHost();
        b.project = new CutSkipStage.Project(blend);
        b.playerManager.gapless = false;
        b.playerManager.loaded = blend.getClip(0).getId();
        b.playerManager.at = 1999 + 200;
        b.editorTimeline.head = 1390;
        tick(b);
        check("late at a transition nothing is forced: clip " + (b.selectedClipIndex + 1), b.selectedClipIndex == 0 && b.seams.isEmpty());

        System.out.println("CutSkipTest: " + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static String shortened(List<Integer> seams) {
        return seams.size() <= 12 ? seams.toString() : seams.subList(0, 12) + " and " + (seams.size() - 12) + " more";
    }
}
