import com.fadcam.ui.faditor.player.ScrubSeek;
import com.fadcam.ui.faditor.player.ScrubSeek.Kind;

/**
 * STU-8c: a slow or resting finger gets the exact frame while it scrubs, one exact seek at a time; the last position
 * of a drag is always exact. A fake player stands in: an exact seek takes a while to draw, and a new seek cancels
 * one that has not drawn yet. The old rule (keyframes only while dragging, the exact frame on lifting only if a flag
 * survived) is the control.
 *
 *   bash tools/jvm-harness/run-scrubseek.sh
 */
public class ScrubSeekTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    /** A player that draws a seek's frame some time after it was sent; a newer seek cancels an undrawn one. */
    static class Player {
        final long exactMs, keyframeMs;
        long dueAt = -1L; boolean dueExact; boolean drawn = true;
        int exactSent, keyframeSent, exactDrawn, cancelledExact;
        boolean lastDrawnExact;
        Player(long exactMs, long keyframeMs) { this.exactMs = exactMs; this.keyframeMs = keyframeMs; }
        void clock(long wall) {
            if (!drawn && dueAt >= 0 && wall >= dueAt) { drawn = true; lastDrawnExact = dueExact; if (dueExact) exactDrawn++; }
        }
        void send(Kind k, long wall) {
            if (!drawn && dueExact) cancelledExact++;
            dueExact = k == Kind.EXACT; dueAt = wall + (dueExact ? exactMs : keyframeMs); drawn = false;
            if (dueExact) exactSent++; else keyframeSent++;
        }
    }

    /** A drag at a steady speed (timeline ms per wall ms), a move every 16 ms. Returns the wall time at its end. */
    static long drag(ScrubSeek s, Player p, long fromTimelineMs, float speed, long forMs, float frameDp, long wall0) {
        int waits = 0;
        for (long t = 0; t <= forMs; t += 16) {
            long wall = wall0 + t;
            p.clock(wall);
            Kind k = s.onMove(fromTimelineMs + Math.round(t * (double) speed), wall, frameDp, p.drawn);
            if (k != Kind.WAIT) p.send(k, wall); else waits++;
        }
        lastWaits = waits;
        return wall0 + forMs;
    }
    static int lastWaits;

    public static void main(String[] args) {
        final float NORMAL_ZOOM = 1.2f;    // one frame is 1.2 dp wide: nothing to aim at
        final float FULL_ZOOM = 13f;       // at full zoom a frame is 13 dp wide

        // ── a fast finger: as before ──────────────────────────────────────────────────────────────────────────
        ScrubSeek s = new ScrubSeek(); Player p = new Player(200, 30);
        drag(s, p, 10_000, 5f, 2000, NORMAL_ZOOM, 1000);
        check("a fast finger (5 s of film a second) gets keyframe seeks (" + p.keyframeSent + " keyframe; "
                + p.exactSent + " exact, the drag's first move before its speed was known)",
                p.keyframeSent > 100 && p.exactSent == 1);
        check("lifting after a fast drag: the exact frame is owed", s.exactOwedOnLift());
        check("and only once", !s.exactOwedOnLift());

        // ── a slow finger: exact frames, one at a time ────────────────────────────────────────────────────────
        s = new ScrubSeek(); p = new Player(200, 30);
        drag(s, p, 10_000, 0.3f, 3000, NORMAL_ZOOM, 1000);
        check("a slow finger (0.3 s of film a second) is shown exact frames while it moves (" + p.exactDrawn
                + " drawn in 3 s on a player that needs 200 ms each)", p.exactDrawn >= 10);
        check("no exact seek is sent while the one before is still decoding (" + p.cancelledExact + " cancelled)",
                p.cancelledExact == 0);
        check("the moves in between wait (" + lastWaits + " of " + (3000 / 16 + 1) + ")", lastWaits > 100);

        // control: exact on every move without waiting starves the picture
        Player naive = new Player(200, 30);
        for (long t = 0; t <= 3000; t += 16) { naive.clock(1000 + t); naive.send(Kind.EXACT, 1000 + t); }
        check("control, exact on every move with no waiting: " + naive.exactDrawn + " frames drawn, "
                + naive.cancelledExact + " seeks cancelled", naive.exactDrawn == 0 && naive.cancelledExact > 150);
        // control: the old rule never shows a frame between keyframes during a drag
        check("control, the old rule: every move of a drag was a keyframe seek", ScrubSeek.oldOnMove() == Kind.KEYFRAME);

        // ── the start of a drag: the speed is not known yet ───────────────────────────────────────────────────
        s = new ScrubSeek();
        check("the first move of a drag, speed unknown: exact (looking for a frame never starts with a keyframe jump)",
                s.onMove(5000, 100, NORMAL_ZOOM, true) == Kind.EXACT);
        check("still inside the measuring stretch: exact", s.onMove(5004, 116, NORMAL_ZOOM, true) == Kind.EXACT);
        check("once measured slow (30 ms of film in 96 ms): exact", s.onMove(5030, 196, NORMAL_ZOOM, true) == Kind.EXACT);
        check("backwards counts the same: slow is slow",
                s.onMove(5000, 292, NORMAL_ZOOM, true) == Kind.EXACT);
        check("then fast (2 s of film in 96 ms): keyframes again", s.onMove(7000, 388, NORMAL_ZOOM, true) == Kind.KEYFRAME);

        // ── zoomed in: a frame is wide enough to aim at ───────────────────────────────────────────────────────
        s = new ScrubSeek(); p = new Player(120, 30);
        drag(s, p, 10_000, 3f, 1500, FULL_ZOOM, 1000);
        check("zoomed in to 13 dp a frame, even a quick finger gets exact frames (" + p.exactDrawn + " drawn, "
                + p.keyframeSent + " keyframe seeks)", p.exactDrawn >= 8 && p.keyframeSent == 0);
        check("at the limit, 6 dp a frame: exact", new ScrubSeek().onMove(0, 0, ScrubSeek.AIM_FRAME_DP, true) == Kind.EXACT);
        s = new ScrubSeek();
        s.onMove(0, 0, ScrubSeek.AIM_FRAME_DP - 0.1f, true);
        check("just under it: by the finger's speed (a fast one gets a keyframe seek)",
                s.onMove(1000, 100, ScrubSeek.AIM_FRAME_DP - 0.1f, true) == Kind.KEYFRAME);

        // ── the finger rests ──────────────────────────────────────────────────────────────────────────────────
        s = new ScrubSeek(); p = new Player(200, 30);
        long end = drag(s, p, 10_000, 5f, 800, NORMAL_ZOOM, 1000);
        p.clock(end + 60);
        check("60 ms after the last move: not yet", !s.restDue(end + 60, p.drawn));
        p.clock(end + ScrubSeek.REST_MS);
        check("the finger has rested 120 ms on a keyframe picture: the exact frame is due", s.restDue(end + ScrubSeek.REST_MS, p.drawn));
        s.restSent(end + ScrubSeek.REST_MS); p.send(Kind.EXACT, end + ScrubSeek.REST_MS);
        check("once sent it is not due again", !s.restDue(end + 400, true));
        check("and lifting owes nothing: the picture is the exact frame already", !s.exactOwedOnLift());

        // ── the last position of a drag ───────────────────────────────────────────────────────────────────────
        s = new ScrubSeek(); p = new Player(200, 30);
        drag(s, p, 10_000, 0.3f, 1000, NORMAL_ZOOM, 1000);
        // the drag's last moves waited behind an exact seek: their position was never sent
        check("a slow drag whose last move waited: the exact frame of the LAST position is owed", s.exactOwedOnLift());
        s = new ScrubSeek();
        s.onMove(5000, 0, FULL_ZOOM, true);
        check("a drag whose last move was sent exact: nothing is owed", !s.exactOwedOnLift());
        s = new ScrubSeek();
        check("a tap (no move at all): nothing is owed, its own seek was exact", !s.exactOwedOnLift());
        check("control, the old rule: with the drag flag cleared under it, no exact frame on lifting",
                !ScrubSeek.oldExactOwedOnLift(false) && ScrubSeek.oldExactOwedOnLift(true));

        // ── an exact seek that never draws does not block for ever ────────────────────────────────────────────
        s = new ScrubSeek();
        s.onMove(5000, 0, FULL_ZOOM, true);
        check("an exact seek in flight: the next move waits", s.onMove(5010, 100, FULL_ZOOM, false) == Kind.WAIT);
        check("still waiting just before 400 ms", s.onMove(5020, 399, FULL_ZOOM, false) == Kind.WAIT);
        check("after 400 ms without a frame the next one goes out", s.onMove(5030, 400, FULL_ZOOM, false) == Kind.EXACT);
        check("a frame drawn frees the way at once", s.onMove(5040, 410, FULL_ZOOM, true) == Kind.EXACT);
        check("while one is in flight the rest is not due either", !s.restDue(410 + ScrubSeek.REST_MS, false)
                && s.restDue(410 + ScrubSeek.IN_FLIGHT_MS, false) == false);   // sent exact to this very position
        check("a move while that one is in flight waits", s.onMove(5050, 600, FULL_ZOOM, false) == Kind.WAIT);
        check("the waited position is owed", s.exactOwed());
        check("and due once the seek before it has drawn", s.restDue(600 + ScrubSeek.REST_MS, true));

        // ── a seek the player did not take ────────────────────────────────────────────────────────────────────
        s = new ScrubSeek();
        s.onMove(5000, 0, FULL_ZOOM, true);
        check("an exact seek sent to where the finger is: nothing owed", !s.exactOwed());
        s.refused();
        check("the player refused it (it holds another clip): the exact frame is owed again", s.exactOwed());
        check("and the next move does not wait for a seek that was never taken",
                s.onMove(5010, 16, FULL_ZOOM, false) == Kind.EXACT);
        s = new ScrubSeek();
        s.onMove(5000, 0, FULL_ZOOM, true); s.refused();
        check("lifting after a refused seek: the exact frame is owed", s.exactOwedOnLift());

        // ── a second drag starts clean ────────────────────────────────────────────────────────────────────────
        s = new ScrubSeek(); p = new Player(200, 30);
        drag(s, p, 10_000, 5f, 600, NORMAL_ZOOM, 1000);
        s.exactOwedOnLift();
        check("a new drag does not inherit the last one's fast speed: its first move is exact",
                s.onMove(20_000, 9000, NORMAL_ZOOM, true) == Kind.EXACT && s.isDragging());

        System.out.println();
        System.out.println("ScrubSeekTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
