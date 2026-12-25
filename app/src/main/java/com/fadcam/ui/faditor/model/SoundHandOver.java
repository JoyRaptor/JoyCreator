package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * How loud a sound lane is under its cross-fade pills ({@link AudioCrossfade}): the one place it is worked out, for the
 * preview, the film and the shading drawn on the tape, so that what is dark is what is not heard (SPEC_AUDIO_UX_V1 §5.1).
 *
 * <p>The lane that hands over goes from full to nothing over the pill and stays there; the one that takes over is not heard
 * before it and goes up to full. A lane with several pills does what the last one said until the next begins, so a sound can
 * hand over and get it back.</p>
 */
public final class SoundHandOver {
    /** Times in ascending order and how loud it is there; straight lines between, level outside. */
    @NonNull private final long[] ms;
    @NonNull private final float[] gain;

    private SoundHandOver(@NonNull long[] ms, @NonNull float[] gain) {
        this.ms = ms;
        this.gain = gain;
    }

    public float at(long t) { return VolumeEnvelope.gainAt(ms, gain, t, 1f); }

    /** Where nothing is heard, as {from, to}; open ends reach to {@link Long#MIN_VALUE} and {@link Long#MAX_VALUE}. */
    @NonNull
    public List<long[]> silent() {
        List<long[]> out = new ArrayList<>();
        int last = ms.length - 1;
        if (gain[0] <= 0f) out.add(new long[]{Long.MIN_VALUE, ms[0]});
        for (int i = 0; i < last; i++) if (gain[i] <= 0f && gain[i + 1] <= 0f) out.add(new long[]{ms[i], ms[i + 1]});
        if (gain[last] <= 0f) out.add(new long[]{ms[last], Long.MAX_VALUE});
        return out;
    }

    /**
     * A lane's curve in the timeline's time, or null when no pill touches it.
     *
     * @param lanes the sound lanes from the top down
     */
    @Nullable
    public static SoundHandOver of(@NonNull List<String> lanes, @NonNull List<AudioCrossfade> pills, @NonNull String lane) {
        List<AudioCrossfade> mine = new ArrayList<>();
        for (AudioCrossfade x : pills) {
            int lower = lanes.indexOf(x.getLowerLaneId());
            if (lower < 1) continue;   // nothing above it any more: the pill is not drawn either
            if (lane.equals(x.getLowerLaneId()) || lane.equals(lanes.get(lower - 1))) mine.add(x);
        }
        if (mine.isEmpty()) return null;
        Collections.sort(mine, (a, b) -> Long.compare(a.getStartMs(), b.getStartMs()));
        List<Long> t = new ArrayList<>();
        List<Float> g = new ArrayList<>();
        for (AudioCrossfade x : mine) {
            boolean takesOver = x.isToLaneAbove() != lane.equals(x.getLowerLaneId());
            float from = t.isEmpty() ? (takesOver ? 0f : 1f) : VolumeEnvelope.gainAt(longs(t), floats(g), x.getStartMs(), 1f);
            while (!t.isEmpty() && t.get(t.size() - 1) >= x.getStartMs()) {   // it begins while the one before still goes on
                t.remove(t.size() - 1);
                g.remove(g.size() - 1);
            }
            t.add(x.getStartMs());
            g.add(from);
            t.add(x.getEndMs());
            g.add(takesOver ? 1f : 0f);
        }
        return new SoundHandOver(longs(t), floats(g));
    }

    /** Works out every sound's curve on its own clock. Returns the sounds that are heard differently now. */
    @NonNull
    public static List<AudioClip> apply(@NonNull Timeline timeline) {
        List<AudioClip> out = new ArrayList<>();
        List<String> lanes = null;
        if (!timeline.getAudioCrossfades().isEmpty()) {
            lanes = new ArrayList<>();
            for (com.fadcam.ui.faditor.layers.Track t : timeline.getAudioTracks()) lanes.add(t.getId());
        }
        for (AudioClip c : timeline.getAudioClips()) {
            SoundHandOver now = lanes == null ? null : of(lanes, timeline.getAudioCrossfades(), c.getLayerId() != null ? c.getLayerId() : "audio");
            if (now != null) now = now.from(c.getOffsetMs(), c.getTrimmedDurationMs());
            if (now == null ? c.getHandOver() == null : now.equals(c.getHandOver())) continue;
            c.setHandOver(now);
            out.add(c);
        }
        return out;
    }

    /** The same on the clock of a sound that begins at {@code startMs}; null when it is at full all through. */
    @Nullable
    private SoundHandOver from(long startMs, long lengthMs) {
        boolean full = at(startMs) == 1f && at(startMs + lengthMs) == 1f;
        long[] t = new long[ms.length];
        for (int i = 0; i < t.length; i++) {
            t[i] = ms[i] - startMs;
            full &= gain[i] == 1f || t[i] < 0 || t[i] > lengthMs;
        }
        return full ? null : new SoundHandOver(t, gain);
    }

    @Override public boolean equals(@Nullable Object o) {
        return o instanceof SoundHandOver && Arrays.equals(ms, ((SoundHandOver) o).ms) && Arrays.equals(gain, ((SoundHandOver) o).gain);
    }

    @Override public int hashCode() { return 31 * Arrays.hashCode(ms) + Arrays.hashCode(gain); }

    private static long[] longs(List<Long> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    private static float[] floats(List<Float> l) {
        float[] a = new float[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }
}
