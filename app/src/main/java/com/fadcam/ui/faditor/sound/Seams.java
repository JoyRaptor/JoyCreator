package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.SpeedSpan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Where a piece was cut out of a recording (W1-P014, pick C1): two pieces of one recording that touch, with a stretch of
 * it missing between them. Nothing is stored for a seam: the two pieces say what is gone, so every cut has one, however
 * it was made (a stretch, a gap, an old project), and undo, save and copy need nothing extra.
 */
public final class Seams {

    /** Two pieces count as touching when they are this close (whole milliseconds at a changed speed). */
    public static final long TOUCH_MS = 3;
    /** Less than this missing is rounding, not a cut. */
    private static final long LEAST_GONE_MS = 5;

    public static final class Seam {
        @NonNull public final AudioClip left, right;
        /** Where it is on the timeline. */
        public final long atMs;
        /** How much of the timeline comes back with it. */
        public final long goneMs;

        Seam(@NonNull AudioClip left, @NonNull AudioClip right) {
            this.left = left;
            this.right = right;
            this.atMs = right.getOffsetMs();
            this.goneMs = SpeedSpan.editorRound(left.getSpeed(), right.getInPointMs() - left.getOutPointMs());
        }
    }

    private Seams() {}

    /** The sounds of {@code clip}'s lane, first to last. */
    @NonNull
    public static List<AudioClip> lane(@NonNull List<AudioClip> all, @NonNull AudioClip clip) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : all) if (sameLane(a, clip)) out.add(a);
        out.sort(Comparator.comparingLong(AudioClip::getOffsetMs));
        return out;
    }

    static boolean sameLane(@NonNull AudioClip a, @NonNull AudioClip b) {
        return Objects.equals(a.getLayerId(), b.getLayerId());
    }

    /** True when {@code r} carries straight on after {@code l}, from later in the same recording. */
    public static boolean touches(@NonNull AudioClip l, @NonNull AudioClip r) {
        return l != r && sameLane(l, r) && Math.abs(r.getOffsetMs() - l.getEndOnTimelineMs()) <= TOUCH_MS
                && l.getSpeed() == r.getSpeed() && recording(l).equals(recording(r))
                && r.getInPointMs() >= l.getOutPointMs() - LEAST_GONE_MS;
    }

    static boolean isSeam(@NonNull AudioClip l, @NonNull AudioClip r) {
        return touches(l, r) && r.getInPointMs() - l.getOutPointMs() >= LEAST_GONE_MS;
    }

    /** Which recording a clip plays: a cleaned copy counts as what it was made from. */
    @NonNull
    static String recording(@NonNull AudioClip a) {
        return a.getBakedFromUri() != null ? a.getBakedFromUri() : String.valueOf(a.getSourceUri());
    }

    /** Every seam on every lane, or only on {@code laneOf}'s. */
    @NonNull
    public static List<Seam> of(@NonNull List<AudioClip> all, @Nullable AudioClip laneOf) {
        List<AudioClip> in = laneOf != null ? lane(all, laneOf) : new ArrayList<>(all);
        in.sort(Comparator.comparing((AudioClip a) -> String.valueOf(a.getLayerId()))
                .thenComparingLong(AudioClip::getOffsetMs));
        List<Seam> out = new ArrayList<>();
        for (int i = 1; i < in.size(); i++) if (isSeam(in.get(i - 1), in.get(i))) out.add(new Seam(in.get(i - 1), in.get(i)));
        return out;
    }

    /** The unbroken recording {@code clip} is a piece of: the pieces that touch it, on both sides, first to last. */
    @NonNull
    public static List<AudioClip> whole(@NonNull List<AudioClip> all, @NonNull AudioClip clip) {
        List<AudioClip> lane = lane(all, clip);
        int i = lane.indexOf(clip);
        if (i < 0) return Collections.singletonList(clip);
        int a = i, b = i;
        while (a > 0 && touches(lane.get(a - 1), lane.get(a))) a--;
        while (b + 1 < lane.size() && touches(lane.get(b), lane.get(b + 1))) b++;
        return new ArrayList<>(lane.subList(a, b + 1));
    }
}
