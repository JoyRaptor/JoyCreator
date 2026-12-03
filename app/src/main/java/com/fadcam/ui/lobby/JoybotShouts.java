package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What Joybot shouts when he is flicked, and what he says on a wall (owner, 12-03): the shout is left BEHIND him, not
 * carried with him. Short ones ("Yeet!", "Oof") are whole words left at the launch point. Long ones ("Weeeeee",
 * "Yeeeeeeeeeeeee") are open-ended: one letter dropped at a time along his path, the gaps growing with his speed, each
 * letter fading where it fell. A wall hit puts "ah / ow / oof / uh / ngk" ON the wall at the point of impact. Pure Java.
 */
public final class JoybotShouts {
    private JoybotShouts() {}

    /** Whole words, left at the launch point. */
    public static final String[] SHORT = {"Yeet!", "Oof"};
    /** Open-ended shouts, dropped letter by letter. */
    public static final String[] LONG = {"Weeeeee", "Aghhhh", "Yeeeeeeeeeeeee", "Waaaaaa"};
    /** Said on a wall at the point of impact. */
    public static final String[] WALL = {"ah", "ow", "oof", "uh", "ngk"};

    /** How long a dropped letter or word lasts, ms. */
    public static final long LETTER_LIFE_MS = 1100L, WORD_LIFE_MS = 1400L, WALL_LIFE_MS = 1000L;
    /** Most letters one flight may drop (a safe cap). */
    public static final int MAX_DROPS = 70;

    /** The shout for this flick: a whole word (one in three) or an open-ended one. */
    @NonNull
    public static String pick(@NonNull Random r, String last) {
        for (int i = 0; i < 6; i++) {
            boolean whole = r.nextInt(3) == 0;
            String[] from = whole ? SHORT : LONG;
            String s = from[r.nextInt(from.length)];
            if (!s.equals(last)) return s;
        }
        return LONG[0];
    }

    /** True for a shout that is left whole at the launch point. */
    public static boolean isWhole(@NonNull String shout) {
        for (String s : SHORT) if (s.equals(shout)) return true;
        return false;
    }

    /** The word for a wall hit (never the last one twice running). */
    @NonNull
    public static String wallWord(@NonNull Random r, String last) {
        String w;
        do { w = WALL[r.nextInt(WALL.length)]; } while (w.equals(last));
        return w;
    }

    /** A bit of text left somewhere (parent coordinates, px) at a time. */
    public static final class Drop {
        public final String text;
        public final float x, y;
        public final long born, life;
        /** True for a wall word, which pops (grows with an overshoot) before it fades. */
        public final boolean pops;
        public Drop(String text, float x, float y, long born, long life, boolean pops) {
            this.text = text; this.x = x; this.y = y; this.born = born; this.life = life; this.pops = pops;
        }
        public boolean alive(long now) { return now - born < life; }
        /** 1 fresh, 0 gone: holds a moment, then fades where it was dropped. */
        public float alpha(long now) {
            float k = (now - born) / (float) life;
            if (k <= 0f) return 1f;
            if (k >= 1f) return 0f;
            return k < .3f ? 1f : 1f - (k - .3f) / .7f;
        }
        /** Size: letters stay 1; a wall word pops up past full size and settles. */
        public float scale(long now) { return pops ? popScale(now - born) : 1f; }
    }

    /** A wall word's size over its first moments: 0 to about 1.35 and back to 1, then drifts bigger as it fades. */
    public static float popScale(long ageMs) {
        if (ageMs <= 0L) return 0f;
        if (ageMs < 120L) { float u = ageMs / 120f; return 1.35f * u * (2f - u); }
        if (ageMs < 260L) return 1.35f - .35f * ((ageMs - 120L) / 140f);
        return 1f + .15f * Math.min(1f, (ageMs - 260L) / 700f);
    }

    /** The letters of an open-ended shout, laid along his path as he flies. */
    public static final class Trail {
        private final String shout;
        private final float dp;
        private int next = 0;
        private float since = 0f, wanted;
        private int total = 0;

        public Trail(@NonNull String shout, float dp) {
            this.shout = shout;
            this.dp = dp;
            this.wanted = 0f;
        }

        /** Gap between two dropped letters, px: grows with speed (dp a second). */
        public static float gap(float speedDpS, float dp) {
            return (12f + Math.min(90f, speedDpS * .045f)) * dp;
        }

        /** Letters dropped as he moved {@code moved} px to ({@code x, y}) at speed {@code speedPxS}; the first letter at once. */
        @NonNull
        public List<Drop> advance(float x, float y, float moved, float speedPxS, long now) {
            List<Drop> out = new ArrayList<>(2);
            since += moved;
            while (total < MAX_DROPS && since >= wanted) {
                since -= wanted;
                wanted = gap(speedPxS / dp, dp);
                char c = shout.charAt(Math.min(next, shout.length() - 1));       // after the end, the last letter goes on
                next++;
                total++;
                if (c != ' ') out.add(new Drop(String.valueOf(c), x, y, now, LETTER_LIFE_MS, false));
                if (wanted <= 0f) break;
            }
            return out;
        }
    }

    /** A short word, left whole where he launched. */
    @NonNull
    public static Drop whole(@NonNull String word, float x, float y, long now) {
        return new Drop(word, x, y, now, WORD_LIFE_MS, false);
    }

    /**
     * The point of impact on the wall (parent coordinates): {@code side} true for a left or right wall ({@code dir} -1 left,
     * 1 right), false for the top (-1) or bottom (1). It is on the wall itself, level with where he hit.
     */
    @NonNull
    public static float[] wallPoint(boolean side, int dir, float botCx, float botCy, float parentW, float parentH) {
        if (side) return new float[]{dir < 0 ? 0f : parentW, clamp(botCy, 0f, parentH)};
        return new float[]{clamp(botCx, 0f, parentW), dir < 0 ? 0f : parentH};
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    /** The word dropped on a wall at impact. */
    @NonNull
    public static Drop wall(@NonNull String word, float x, float y, long now) {
        return new Drop(word, x, y, now, WALL_LIFE_MS, true);
    }
}
