package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** EQ-1b: what the timeline shows of a sound's keys: one mark per moment, and a bleeped word as its stretch, not its four keys. */
public final class SoundKeyMarks {
    /** Keys nearer than this are one mark, as the picture keys' are. */
    static final long ONE_MARK_MS = 66;

    @NonNull public final List<Long> keys = new ArrayList<>();
    /** {from, to} of every bleeped stretch. */
    @NonNull public final List<long[]> bleeps = new ArrayList<>();

    private SoundKeyMarks() {}

    @NonNull
    public static SoundKeyMarks of(@NonNull AudioFxStack s) {
        SoundKeyMarks m = new SoundKeyMarks();
        TreeSet<Long> all = new TreeSet<>();
        for (AudioFxCard c : s.cards()) {
            if (!(AudioFxTypes.TONE.equals(c.id) && c.get("bleep") > 0.5f)) { all.addAll(c.keyTimes()); continue; }
            long from = -1;
            for (Long t : c.keyTimes()) {
                boolean on = c.getAt("cover", t) > 0.5f;
                if (on && from < 0) from = t;
                if (!on && from >= 0) { m.bleeps.add(new long[]{from, t}); from = -1; }
            }
        }
        long last = Long.MIN_VALUE / 2;
        for (long t : all) if (t - last > ONE_MARK_MS) { m.keys.add(t); last = t; }
        return m;
    }
}
