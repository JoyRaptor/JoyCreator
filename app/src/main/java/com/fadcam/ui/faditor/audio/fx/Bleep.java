package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Map;

/**
 * GEN-1: a word bleeped out. One Tone card on the clip holds all its bleeps: silent and clear, and at each bleeped word
 * keys that bring a 1 kHz tone in and the clip out, two milliseconds at each edge. The recording is not touched, and the
 * card shows what was done.
 */
public final class Bleep {
    private static final long EDGE = 2;
    private static final Map<String, Float> ON = Map.of("level", 0.3f, "cover", 1f), OFF = Map.of("level", 0f, "cover", 0f);

    private Bleep() {}

    /** The card that holds the clip's bleeps, or null. */
    @Nullable
    public static AudioFxCard card(@Nullable AudioFxStack s) {
        if (s != null) for (AudioFxCard c : s.cards()) if (AudioFxTypes.TONE.equals(c.id) && c.get("bleep") > 0.5f) return c;
        return null;
    }

    /** Whether the sound at {@code ms} on the clip's clock is bleeped. */
    public static boolean at(@Nullable AudioFxStack s, long ms) {
        AudioFxCard c = card(s);
        return c != null && c.enabled && c.getAt("cover", ms) > 0.5f;
    }

    /** Bleep from {@code from} to {@code to}, or clear it when its middle is bleeped already. Returns whether it is bleeped now. */
    public static boolean toggle(@NonNull AudioFxStack s, long from, long to) {
        from = Math.max(0, from);
        to = Math.max(from + 40, to);
        AudioFxCard c = card(s);
        if (c != null && c.getAt("cover", (from + to) / 2.0) > 0.5f) {
            boolean before = from > EDGE && c.getAt("cover", from - EDGE) > 0.5f, after = c.getAt("cover", to + EDGE) > 0.5f;
            for (Long k : c.keyTimes()) if (k >= from - EDGE && k <= to + EDGE) c.dropKey(k);
            // a neighbour that is still bleeped keeps its own edge
            if (before) { c.putKey(from - EDGE, ON); c.putKey(from, OFF); }
            if (after) { c.putKey(to, OFF); c.putKey(to + EDGE, ON); }
            if (!c.hasKeys()) s.remove(s.cards().indexOf(c));
            return false;
        }
        if (c == null) {
            c = s.add(AudioFxTypes.TONE);
            c.set("bleep", 1);
            c.set("hz", 1000);
            c.set("level", 0);
        }
        boolean before = c.getAt("cover", from - EDGE) > 0.5f, after = c.getAt("cover", to + EDGE) > 0.5f;
        for (Long k : c.keyTimes()) if (k >= from - EDGE && k <= to + EDGE) c.dropKey(k);
        if (from > 0) c.putKey(Math.max(0, from - EDGE), before ? ON : OFF);
        c.putKey(from, ON);
        c.putKey(to, ON);
        c.putKey(to + EDGE, after ? ON : OFF);
        return true;
    }
}
