package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.model.AudioClip;

import java.util.ArrayList;
import java.util.List;

/** Cards on a stretch of a sound (W1-P014, pick E1): put on, taken off, and where they are. All times are the recording's. */
public final class StretchEdit {
    private StretchEdit() {}

    /** Edges this near each other are the same edge. */
    static final long SAME_MS = 40;

    /** Which button made a card, or null for a card that is not on a stretch. */
    @Nullable
    public static String kind(@NonNull AudioFxCard c) {
        if (!c.hasStretch()) return null;
        if (AudioFxTypes.QUIET.equals(c.id)) return StretchCards.QUIET;
        if (AudioFxTypes.CLEAN.equals(c.id)) return StretchCards.CLEAN;
        return AudioFxTypes.TONE.equals(c.id) ? StretchCards.BLEEP : null;
    }

    /** Whether all of {@code from} to {@code to} has a card of this kind, switched on. */
    public static boolean on(@Nullable AudioFxStack s, @NonNull String kind, long from, long to) {
        long at = from;
        for (boolean more = s != null; more; ) {   // one card may carry on where another ends
            more = false;
            for (AudioFxCard c : s.cards()) {
                if (!c.enabled || !kind.equals(kind(c)) || c.stretchFrom() > at + SAME_MS || c.stretchTo() <= at + SAME_MS) continue;
                at = c.stretchTo();
                more = true;
            }
            if (at >= to - SAME_MS) return true;
        }
        return false;
    }

    /** Put it on. It joins one of its kind that it touches; Quiet and Bleep take each other's place. */
    public static void put(@NonNull AudioFxStack s, @NonNull String kind, long from, long to, @Nullable String file) {
        if (StretchCards.CLEAN.equals(kind)) {
            take(s, kind, from, to);
            AudioFxCard c = s.add(AudioFxTypes.CLEAN);
            c.setStretch(from, to);
            c.file = file;
            return;
        }
        take(s, StretchCards.QUIET.equals(kind) ? StretchCards.BLEEP : StretchCards.QUIET, from, to);
        AudioFxCard one = null;
        for (int i = 0; i < s.size(); i++) {
            AudioFxCard c = s.get(i);
            if (!kind.equals(kind(c)) || c.stretchTo() < from - SAME_MS || c.stretchFrom() > to + SAME_MS) continue;
            from = Math.min(from, c.stretchFrom());
            to = Math.max(to, c.stretchTo());
            if (one == null) one = c;
            else s.remove(i--);
        }
        if (one == null) {
            one = s.add(StretchCards.QUIET.equals(kind) ? AudioFxTypes.QUIET : AudioFxTypes.TONE);
            if (StretchCards.BLEEP.equals(kind)) {
                one.set("hz", 1000);
                one.set("cover", 1);
            }
        }
        one.enabled = true;
        one.setStretch(from, to);
    }

    /** Take it off here; what is left of a card on either side stays. */
    public static void take(@NonNull AudioFxStack s, @NonNull String kind, long from, long to) {
        for (int i = 0; i < s.size(); i++) {
            AudioFxCard c = s.get(i);
            if (!kind.equals(kind(c)) || c.stretchTo() <= from || c.stretchFrom() >= to) continue;
            long a = c.stretchFrom(), b = c.stretchTo();
            boolean before = from - a >= SAME_MS, after = b - to >= SAME_MS;
            if (before && after) s.duplicate(i);
            if (before) c.setStretch(a, from);
            if (after) s.get(before ? ++i : i).setStretch(to, b);
            if (!before && !after) s.remove(i--);
        }
    }

    /** A card as it stands under one piece's wave, in the timeline's time. */
    public static final class Bar {
        @NonNull public final String kind;
        public final long from, to;
        public final boolean on;

        Bar(@NonNull String kind, long from, long to, boolean on) {
            this.kind = kind;
            this.from = from;
            this.to = to;
            this.on = on;
        }
    }

    /** What of a card is heard in this piece, on the timeline; null when none of it is. */
    @Nullable
    public static long[] heard(@NonNull AudioClip a, @NonNull AudioFxCard c) { return heard(a, c.stretchFrom(), c.stretchTo()); }

    @Nullable
    static long[] heard(@NonNull AudioClip a, long from, long to) {
        from = Math.max(from, a.getInPointMs());
        to = Math.min(to, a.getOutPointMs());
        return to <= from ? null : new long[]{a.sourceToTimelineMs(from), a.sourceToTimelineMs(to)};
    }

    @NonNull
    public static List<Bar> bars(@NonNull AudioClip a) {
        List<Bar> out = new ArrayList<>();
        AudioFxStack s = a.getAudioFx();
        if (s != null) for (AudioFxCard c : s.cards()) {
            String k = kind(c);
            long[] t = k == null ? null : heard(a, c);
            if (t != null) out.add(new Bar(k, t[0], t[1], c.enabled && !(StretchCards.CLEAN.equals(k) && a.isBakedSource())));
        }
        return out;
    }
}
