package com.fadcam.ui.lobby;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Joybot's small acts while nothing is happening. Pure Java, no Android: what to play, when, how often and the
 * cooldowns, so the schedule can be tested on the PC. {@link JoybotDirector} plays the pick with
 * {@code JoybotActs.idleFilm}. Written up in {@code tasks/joybot/IDLES_20261204.md}.
 *
 * <p>Owner, 12-04: "He should have some more calm, idle animations. Every once in a while, he could take out the
 * paintbrush and start switching it back and forth like he's painting. Reading is good. You can also read the scroll."
 * And: "He no longer reads or falls asleep. He just sits there twitching, which is distracting." So these are calm,
 * every 20 to 40 seconds at most, each one a small story that starts and ends on his home pose (cell 0 of every
 * sheet), with the thing he uses coming out of his chest and going back in. The frames were chosen by looking at
 * every drawing (12-04), not guessed from names. His long rest is unchanged: he settles, reads his book from 45 s and
 * falls asleep at 3 minutes (acts.json "idleAfterSeconds"); while he reads he may now and then put the book down to
 * paint or jot something, and near the end he nods off once before he really sleeps.</p>
 */
final class JoybotIdles {
    private JoybotIdles() {}

    /** What is going on when he is about to pick. */
    static final class Ctx {
        /** Seconds since he settled (the reading and sleep clock). */
        long idleSec;
        /** True while he is reading his book (his long rest has begun). */
        boolean reading;
        /** Where he is: "chat", "home", "studio" … (free text from the screen; null = unknown). */
        String room;
        /** Hour of the day 0-23. */
        int hour = 12;
        /** What the user last did: "tap", "job-done", "open", "typed" … or null. */
        String lastUser;
        /** Seconds since that. */
        long lastUserAgoSec = Long.MAX_VALUE;
        /** The idle act he did last (from the history), or null. */
        String lastIdle;
    }

    /** What has played, for cooldowns. */
    static final class History {
        String lastId;
        long lastAnyAt = Long.MIN_VALUE / 2;
        final Map<String, Long> at = new HashMap<>();

        void played(String id, long nowMs) { lastId = id; lastAnyAt = nowMs; at.put(id, nowMs); }
    }

    interface Trigger { float weight(Ctx c); }

    static final class Idle {
        final String id, act;
        final int[] frames, holds;
        final float hopDp, hopMs, driftDp, driftMs, scale;
        final boolean sparks;
        final String body;
        final long cooldownMs;
        final Trigger trigger;

        Idle(String id, String act, int[] frames, int[] holds, float hopDp, float hopMs, float driftDp, float driftMs,
             float scale, boolean sparks, String body, long cooldownMs, Trigger trigger) {
            this.id = id; this.act = act; this.frames = frames; this.holds = holds;
            this.hopDp = hopDp; this.hopMs = hopMs; this.driftDp = driftDp; this.driftMs = driftMs;
            this.scale = scale; this.sparks = sparks; this.body = body; this.cooldownMs = cooldownMs; this.trigger = trigger;
        }

        /** How long one play lasts, in ticks of its sheet. */
        int ticks() {
            int t = 0;
            for (int i = 0; i < frames.length; i++) t += holds != null ? Math.max(1, holds[i]) : 1;
            return t;
        }
    }

    /** Never two acts closer than this (ms), whatever their own cooldowns say. */
    static final long MIN_GAP_MS = 18_000L;
    /** The first act after he settles: 10 to 18 s. Then 20 to 40 s while awake, 40 to 70 s while he reads. */
    static final int FIRST_MIN_MS = 10_000, FIRST_SPAN_MS = 8_000;
    static final int GAP_MIN_MS = 20_000, GAP_SPAN_MS = 20_000;
    static final int READING_MIN_MS = 40_000, READING_SPAN_MS = 30_000;
    /** He nods off once before he really sleeps (at 180 s): only from here on. */
    static final long DOZE_FROM_SEC = 110L;

    static boolean night(int h) { return h >= 21 || h < 5; }
    static boolean recent(Ctx c, String what, long withinSec) {
        return what.equals(c.lastUser) && c.lastUserAgoSec <= withinSec;
    }

    // Frames are cells of that act's own picture; holds are ticks at its sheet's rate (8 a second, sleeping 6).
    static final Idle[] ALL = {
        // He looks round: to one side, a long look, to the other, a long look, back to you. (listen 0-7: head turns)
        new Idle("look-round", "listen", new int[]{0, 1, 2, 3, 4, 5, 6, 7, 7, 6, 5, 4, 3, 2, 1, 0},
                new int[]{2, 2, 2, 3, 10, 2, 2, 3, 12, 2, 2, 2, 2, 2, 2, 2},
                0, 0, 0, 0, 1f, false, null, 70_000L, c -> c.reading ? 0f : c.idleSec >= 8 ? 1.3f : 0f),
        // The paintbrush (owner, 12-04): out of his chest, strokes back and forth, holds it up to admire, puts it back.
        new Idle("paint", "painting", new int[]{0, 8, 9, 2, 3, 4, 5, 6, 5, 4, 3, 2, 3, 4, 5, 6, 7, 7, 8, 0},
                new int[]{1, 2, 2, 1, 1, 1, 1, 2, 1, 1, 1, 2, 1, 1, 1, 2, 6, 6, 2, 1},
                0, 0, 0, 0, 1f, false, "paint", 150_000L, c -> c.reading ? 0.8f : c.idleSec >= 12 ? 1.2f : 0f),
        // The scroll (owner, 12-04): unrolls it, reads down it, a little "ah!", rolls it up.
        new Idle("scroll", "reading-transcript", new int[]{0, 1, 2, 3, 4, 5, 6, 5, 4, 7, 8, 9, 8, 1, 0},
                new int[]{1, 2, 3, 3, 4, 6, 3, 3, 3, 4, 6, 4, 4, 2, 1},
                0, 0, 0, 0, 1f, false, "read", 180_000L, c -> c.reading ? 0.5f : c.idleSec >= 18 ? 1f : 0f),
        // Notes: the pad out, a few lines, pencil up while he thinks, back to the ready pose, a few more, put away.
        new Idle("jot", "taking-notes", new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 8, 3, 4, 5, 6, 7, 6, 5, 4, 3, 2, 1, 0},
                new int[]{1, 2, 2, 2, 1, 1, 1, 2, 6, 6, 2, 1, 1, 1, 1, 1, 1, 1, 3, 2, 2, 1},
                0, 0, 0, 0, 1f, false, "notes", 150_000L, c -> c.reading ? 0.5f : c.idleSec >= 10 ? 1f : 0f),
        // A quiet ponder: a gear out, hand to his chin, the gears turn, he stays with it, then lets it go.
        new Idle("ponder", "think", new int[]{0, 1, 2, 3, 4, 5, 5, 6, 7, 8, 9, 9, 1, 0},
                new int[]{1, 2, 2, 2, 3, 8, 8, 3, 3, 3, 8, 8, 2, 1},
                0, 0, 0, 0, 1f, false, null, 120_000L, c -> c.reading ? 0f : c.idleSec >= 10 ? 1f : 0f),
        // ...and now and then, the ponder pays off: a light bulb.
        new Idle("idea", "having-idea", new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 1, 0},
                new int[]{1, 2, 2, 2, 2, 2, 2, 2, 3, 6, 2, 1},
                0, 0, 0, 0, 1f, false, "idea", 300_000L,
                c -> c.reading ? 0f : "ponder".equals(c.lastIdle) ? 2.5f : c.idleSec >= 20 ? 0.25f : 0f),
        // Late in his reading he nods off once, then startles back awake (sleeping 0-7 slowly, then a snap to 0).
        new Idle("doze", "sleeping", new int[]{0, 1, 2, 3, 4, 5, 6, 6, 5, 6, 7, 6, 4, 2, 0},
                new int[]{2, 3, 4, 5, 6, 8, 10, 6, 3, 6, 8, 2, 1, 1, 2},
                0, 0, 0, 0, 1f, false, null, 240_000L,
                c -> c.reading && c.idleSec >= DOZE_FROM_SEC ? 2f : !c.reading && night(c.hour) && c.idleSec >= 30 ? 0.4f : 0f),
        // A salute when you come back to him.
        new Idle("wave", "salute", new int[]{0, 1, 2, 3, 4, 5, 5, 6, 6, 7, 7, 6, 6, 7, 2, 1, 0},
                new int[]{1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1},
                0, 0, 0, 0, 1f, false, "greet", 200_000L, c -> !c.reading && recent(c, "open", 15) ? 4f : 0f),
        // A small bow after a job is done.
        new Idle("bow", "bow", new int[]{0, 1, 2, 3, 4, 5, 6, 6, 6, 7, 8, 9, 0},
                new int[]{1, 1, 1, 2, 2, 2, 4, 4, 4, 2, 2, 2, 1},
                0, 0, 0, 0, 1f, false, "greet", 300_000L, c -> !c.reading && recent(c, "job-done", 120) ? 3f : 0f),
    };

    /** Eligible now: its trigger fires, its own cooldown is over, it is not the last one played, the global gap is over. */
    static boolean eligible(Idle i, Ctx c, History h, long nowMs) {
        if (i.id.equals(h.lastId)) return false;
        if (nowMs - h.lastAnyAt < MIN_GAP_MS) return false;
        Long last = h.at.get(i.id);
        if (last != null && nowMs - last < i.cooldownMs) return false;
        return i.trigger.weight(c) > 0f;
    }

    /** One act by weight among the eligible, or null when none fits right now. */
    static Idle pick(Ctx c, History h, long nowMs, Random dice) {
        c.lastIdle = h.lastId;
        float sum = 0f;
        for (Idle i : ALL) if (eligible(i, c, h, nowMs)) sum += i.trigger.weight(c);
        if (sum <= 0f) return null;
        float r = dice.nextFloat() * sum;
        Idle lastOk = null;
        for (Idle i : ALL) {
            if (!eligible(i, c, h, nowMs)) continue;
            lastOk = i;
            r -= i.trigger.weight(c);
            if (r <= 0f) return i;
        }
        return lastOk;
    }

    /** The wait before the next try, ms: never a rhythm you can count. */
    static long nextDelayMs(Random dice, boolean first, boolean reading) {
        if (reading) return READING_MIN_MS + dice.nextInt(READING_SPAN_MS);
        if (first) return FIRST_MIN_MS + dice.nextInt(FIRST_SPAN_MS);
        return GAP_MIN_MS + dice.nextInt(GAP_SPAN_MS);
    }
}
