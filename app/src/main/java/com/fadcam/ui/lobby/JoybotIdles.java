package com.fadcam.ui.lobby;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Joybot's small idle acts (job 22, owner 12-03: "7 or 8 more idle animations ... so that he is an interesting character
 * to watch when nothing's happening"). Pure Java, no Android: what to play, when, how often, and the cooldowns, so the
 * schedule can be tested on the PC. {@link JoybotDirector} plays the pick with {@code framesFilm}.
 *
 * <p>Every idle is built only from frames he already has (an existing sheet, chosen cells, how long each is held) plus
 * body motion on top (hop, drift, squash/scale, sparks). Written up in {@code tasks/joybot/IDLES_20261203.md}.</p>
 */
final class JoybotIdles {
    private JoybotIdles() {}

    /** What is going on when he is about to pick. */
    static final class Ctx {
        /** Seconds he has been resting (idle mood) without anything else. */
        long idleSec;
        /** Where he is: "chat", "home", "music", "studio" … (free text from the screen; null = unknown). */
        String room;
        /** Hour of the day 0-23. */
        int hour = 12;
        /** What the user last did: "tap", "job-done", "open", "typed" … or null. */
        String lastUser;
        /** Seconds since that. */
        long lastUserAgoSec = Long.MAX_VALUE;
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
    }

    /** Never two idles closer than this (ms), whatever their own cooldowns say. */
    static final long MIN_GAP_MS = 9_000L;
    /** The wait before the next try, ms: 14 to 30 s, never a rhythm you can count. */
    static final int GAP_MIN_MS = 14_000, GAP_SPAN_MS = 16_000;

    static boolean night(int h) { return h >= 21 || h < 5; }
    static boolean recent(Ctx c, String what, long withinSec) {
        return what.equals(c.lastUser) && c.lastUserAgoSec <= withinSec;
    }
    static boolean room(Ctx c, String r) { return r.equals(c.room); }

    static final Idle[] ALL = {
        // 1 He notices something off-screen and leans out to peek, then comes back.
        new Idle("peek", "listening", new int[]{0, 1, 2, 3, 4, 3, 4, 2, 1, 0}, new int[]{1, 2, 2, 5, 6, 3, 6, 2, 2, 1},
                0, 0, 16, 2600, 1f, false, "talk", 90_000L, c -> c.idleSec >= 12 ? 1.2f : 0f),
        // 2 He tries to balance on one ring and wobbles.
        new Idle("wobble", "oops", new int[]{6, 7, 6, 8, 9, 8, 7, 6, 9, 7}, new int[]{2, 2, 2, 2, 3, 2, 2, 2, 3, 3},
                3, 420, 7, 1100, 1f, false, "nervous", 120_000L, c -> c.idleSec >= 15 ? 1f : 0f),
        // 3 He yawns, nods off, then startles awake. Likelier at night.
        new Idle("nod-off", "sleeping", new int[]{0, 1, 2, 3, 4, 5, 4, 5, 6, 5, 6, 2, 1, 0}, new int[]{2, 2, 3, 3, 4, 6, 4, 6, 5, 4, 3, 1, 1, 2},
                7, 360, 0, 0, 1.05f, false, "nervous", 240_000L, c -> c.idleSec < 25 ? 0f : night(c.hour) ? 3f : 0.8f),
        // 4 He polishes his face with the back of his hand.
        new Idle("polish", "taking-notes", new int[]{3, 4, 5, 6, 5, 4, 5, 6, 4, 3}, new int[]{2, 2, 2, 2, 2, 2, 2, 2, 3, 3},
                0, 0, 0, 0, 1.08f, true, null, 150_000L, c -> c.idleSec >= 20 ? 1f : 0f),
        // 5 He practises a bow, and overdoes it. Likelier just after a job is done.
        new Idle("over-bow", "bow", new int[]{0, 1, 2, 3, 4, 5, 6, 6, 6, 6, 7, 6, 6, 7, 8, 9, 0}, new int[]{1, 1, 1, 2, 2, 2, 3, 3, 3, 3, 2, 4, 4, 2, 2, 2, 1},
                6, 520, 0, 0, 1.12f, false, "greet", 300_000L, c -> recent(c, "job-done", 120) ? 4f : c.idleSec >= 30 ? 0.5f : 0f),
        // 6 He plays with a speck of dust, chasing it side to side.
        new Idle("dust", "confused", new int[]{0, 1, 2, 3, 4, 5, 4, 3, 2, 3, 4, 5, 1, 0}, new int[]{2, 2, 2, 2, 3, 2, 2, 2, 2, 2, 3, 2, 2, 1},
                4, 700, 20, 1900, 1f, true, "think", 120_000L, c -> c.idleSec >= 10 ? 1f : 0f),
        // 7 A tiny dance, only while the music room is open.
        new Idle("music-dance", "double-point", new int[]{4, 4, 5, 5, 6, 4, 7, 7, 8, 9, 9, 8, 7, 5, 4}, null,
                5, 480, 9, 1800, 1f, true, "cheer", 100_000L, c -> room(c, "music") && c.idleSec >= 6 ? 3f : 0f),
        // 8 He looks at the user and waves: when they have just come back, or been quiet a while.
        new Idle("wave", "salute", new int[]{0, 1, 2, 3, 4, 5, 5, 6, 6, 7, 7, 6, 6, 7, 2, 1, 0}, new int[]{1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1},
                0, 0, 0, 0, 1.06f, false, "greet", 200_000L,
                c -> recent(c, "open", 15) ? 4f : (c.lastUser != null && c.lastUserAgoSec >= 40 && c.idleSec >= 40) ? 0.6f : 0f),
    };

    /** Eligible now: its trigger fires, its own cooldown is over, it is not the last one played, the global gap is over. */
    static boolean eligible(Idle i, Ctx c, History h, long nowMs) {
        if (i.id.equals(h.lastId)) return false;
        if (nowMs - h.lastAnyAt < MIN_GAP_MS) return false;
        Long last = h.at.get(i.id);
        if (last != null && nowMs - last < i.cooldownMs) return false;
        return i.trigger.weight(c) > 0f;
    }

    /** One idle by weight among the eligible, or null when none fits right now. */
    static Idle pick(Ctx c, History h, long nowMs, Random dice) {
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

    static long nextDelayMs(Random dice) { return GAP_MIN_MS + dice.nextInt(GAP_SPAN_MS); }
}
