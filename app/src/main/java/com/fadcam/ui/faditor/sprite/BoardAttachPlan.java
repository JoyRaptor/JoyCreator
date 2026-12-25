package com.fadcam.ui.faditor.sprite;

import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Joy Brush "Send to Studio" into an EXISTING project: where the sent board lands on that project's timeline, and which id
 * its sheet keeps. Pure rules (no Android), so the harness can check them.
 *
 * A board sent into a new project is the whole project. Sent into one that already has a video or a song it is one more
 * layer on top: it runs over the whole project and loops, at half the canvas and centred, so it is seen at once and one
 * drag away from where the person wants it. An empty project (nothing on the timeline yet) behaves like a new one
 * ({@link #onEmpty}).
 */
public final class BoardAttachPlan {
    private BoardAttachPlan() {}

    /** Share of the canvas the sent animation covers when it lands on top of other things. */
    public static final float OVER_SIZE = 0.5f;

    public static final class Placement {
        public final long startMs;
        public final long endMs;
        /** {@code "loop"}, {@code "pingpong"} or {@code "hold"}, as {@link SpriteOverlayItem#setEndBehavior} takes it. */
        public final String endBehavior;
        public final float sizeFraction;

        Placement(long startMs, long endMs, String endBehavior, float sizeFraction) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.endBehavior = endBehavior;
            this.sizeFraction = sizeFraction;
        }
    }

    /** What a send does about a sheet the project may already hold. */
    public static final class Resend {
        public static final int NEW = 0, UNCHANGED = 1, UPDATE = 2;
        public final int kind;
        public final String sheetId;
        Resend(int kind, String sheetId) { this.kind = kind; this.sheetId = sheetId; }
    }

    /**
     * @param projectMs how long the project already runs (its timeline's total), 0 or less when it is empty
     * @param animMs    how long one pass of the sent animation takes (at least 1)
     */
    public static Placement onExisting(long projectMs, long animMs) {
        long cycle = Math.max(1L, animMs);
        if (projectMs <= 0L) return new Placement(0L, cycle, "hold", 1f);
        // A project shorter than one pass still shows the whole pass: the overlay is never cut below the animation.
        return new Placement(0L, Math.max(projectMs, cycle), "loop", OVER_SIZE);
    }

    /** The shortest film a sprite makes on its own: one pass is often under a second, too short to see. */
    static final long AT_LEAST_MS = 3000L;

    /**
     * A sprite that is the whole project, at least {@link #AT_LEAST_MS} long: whole passes of a loop, a ping-pong as many
     * times there and back; one that plays once, its one pass, and then its last picture held.
     *
     * @param type the clip's own way to play: {@code "loop"}, {@code "pingpong"} or {@code "once"}
     */
    public static Placement onEmpty(long passMs, String type) {
        long pass = Math.max(1L, passMs);
        if ("once".equals(type)) return new Placement(0L, Math.max(AT_LEAST_MS, pass), "hold", 1f);
        long times = Math.max(1L, (AT_LEAST_MS + pass - 1) / pass);
        return new Placement(0L, pass * times, "pingpong".equals(type) ? "pingpong" : "loop", 1f);
    }

    /** One pass in ms: every picture for as long as it is held, a ping-pong there and back. {@code weights} may be empty. */
    public static long passMs(java.util.List<Integer> weights, int frames, String type, float fps) {
        long ticks = "pingpong".equals(type) ? SequenceTiming.pingPongPeriod(weights, frames)
                : SequenceTiming.totalWeight(weights, frames);
        return Math.max(1L, Math.round(Math.max(1L, ticks) * 1000.0 / Math.max(0.5f, fps)));
    }

    /** The black film under a sprite on its own is a still: it can be drawn out to this, whatever it starts at. */
    static final long STILL_MAX_MS = 60 * 60 * 1000L;

    /** How many times its own size a sprite's canvas is: whole, so its pixels stay even; big enough to be a film; even sides. */
    public static int canvasTimes(int w, int h) {
        int small = Math.max(1, Math.min(w, h)), big = Math.max(1, Math.max(w, h));
        int k = Math.max(1, (720 + small - 1) / small);
        while (k > 1 && (long) big * k > 3840) k--;
        if (((w * k) % 2 != 0 || (h * k) % 2 != 0) && (long) big * (k + 1) <= 4096) k++;
        return k;
    }

    /** No side of a film is shorter than this: phones' video encoders refuse the rest (a GIF of 1001 x 3 made a film 12 pixels high). */
    static final int FILM_SIDE = 144;

    /** The film a sprite of this size makes on its own: {width, height, the sprite's own height in it}. A very thin sprite has room round it. */
    public static int[] canvas(int w, int h) {
        int k = canvasTimes(w, h);
        return new int[]{Math.max(FILM_SIDE, w * k), Math.max(FILM_SIDE, h * k), h * k};
    }

    /**
     * The id the sheet keeps in the project. A board sent twice into the same project must not share a sheet id (the
     * second would replace the first's pictures), so a taken id is swapped for a fresh one.
     */
    /**
     * A JoyBrush board's sheet id is the board's own id, so the same board sent again arrives under an id the project
     * already holds. Same picture: nothing is added (no second copy of the file, no second layer). Changed picture: the
     * sheet is updated where it is. Any other id is a new sheet. Fingerprints are {@code Fingerprint.of}; a null one
     * (the held picture is gone or unreadable) counts as changed.
     */
    public static Resend onSend(String wanted, String newFingerprint, Map<String, String> fingerprintById,
                                Supplier<String> fresh) {
        if (wanted != null && !wanted.isEmpty() && fingerprintById.containsKey(wanted)) {
            String held = fingerprintById.get(wanted);
            boolean same = held != null && held.equals(newFingerprint);
            return new Resend(same ? Resend.UNCHANGED : Resend.UPDATE, wanted);
        }
        return new Resend(Resend.NEW, sheetIdFor(wanted, fingerprintById.keySet(), fresh));
    }

    public static String sheetIdFor(String wanted, Set<String> taken, Supplier<String> fresh) {
        if (wanted == null || wanted.isEmpty() || taken.contains(wanted)) {
            String id = fresh.get();
            while (taken.contains(id)) id = fresh.get();
            return id;
        }
        return wanted;
    }
}
