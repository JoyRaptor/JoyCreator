package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Taking several film clips out at once (UX-GRP). In ripple mode the film closes up and every layer stays with its
 * footage; in gap mode black of the same length is left where each clip was, so nothing after it moves.
 */
public final class FilmRemoval {

    private FilmRemoval() { }

    /** Whether at least one real clip would be left: the film is what everything else is drawn on. */
    public static boolean leavesFilm(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        for (int i = 0; i < FilmState.realCount(tl); i++) if (!ids.contains(tl.getClip(i).getId())) return true;
        return false;
    }

    /** Take the picked film clips out; null (and nothing changed) when none are picked or a gap could not be made. */
    @Nullable
    public static MoveStep remove(@NonNull Timeline tl, @NonNull Collection<String> ids, @Nullable FilmState.GapMaker gaps) {
        boolean leaveGap = "gap".equals(tl.getRippleMode());
        FilmState before = FilmState.capture(tl);
        List<Clip> wanted = new ArrayList<>();
        int n = 0;
        for (Clip c : tl.getClips()) {
            if (!ids.contains(c.getId())) { wanted.add(c); continue; }
            n++;
            if (!leaveGap) continue;
            Clip black = gaps == null ? null : gaps.gap(FilmState.spanMs(c));
            if (black == null) return null;
            wanted.add(black);
        }
        if (n == 0) return null;
        Map<String, Long> was = tl.beginStructural();
        FilmState.reorder(tl, wanted);
        Timeline.AnchorShiftResult shift = tl.endStructural(was);
        tl.resyncAttachedVisualizers();
        tl.rebaselineLinkOffsets();
        MoveStep step = new MoveStep(tl, before, 0L, n, true, true);
        step.shift = shift;
        return step;
    }
}
