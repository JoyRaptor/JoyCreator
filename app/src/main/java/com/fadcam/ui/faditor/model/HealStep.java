package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Two halves of a cut become one clip again, and apart again: the left one takes the right one's footage, its keys, what
 * is struck out of it, its repeat after the end and its titles, and the transition after it. What joined the two is gone.
 */
public final class HealStep {
    private final Timeline tl;
    private final int seam;
    private final Clip left, right;
    private final long leftOut, rightOut, fadeOut, loopAfter;
    private final List<long[]> struck;
    /** Titles on the right half, and how far into it. */
    private final Map<TextOverlayItem, Long> titles = new LinkedHashMap<>();
    private final ClipKeys keys;
    private final List<Transition> transitions;

    public HealStep(@NonNull Timeline tl, int seam) {
        this.tl = tl;
        this.seam = seam;
        left = tl.getClip(seam);
        right = tl.getClip(seam + 1);
        leftOut = left.getOutPointMs();
        rightOut = right.getOutPointMs();
        fadeOut = left.getMasterFadeOutMs();
        keys = ClipKeys.of(left);
        transitions = tl.snapshotTransitions();
        loopAfter = left.getLoopAfterMs();
        struck = new ArrayList<>(left.getRemovedSpans());
        for (TextOverlayItem o : tl.getTextOverlays()) if (right.getId().equals(o.getHostClipId())) titles.put(o, o.getHostOffsetMs());
    }

    public void redo() {
        left.setOutPointMs(rightOut);
        ClipKeys.join(left, right);
        List<long[]> all = new ArrayList<>(struck);
        for (long[] s : right.getRemovedSpans()) {
            long[] last = all.isEmpty() ? null : all.get(all.size() - 1);
            if (last != null && s[0] <= last[1]) all.set(all.size() - 1, new long[]{last[0], Math.max(last[1], s[1])});
            else all.add(new long[]{s[0], s[1]});
        }
        left.setRemovedSpans(all);
        left.setLoopAfterMs(right.getLoopAfterMs());
        tl.removeClip(seam + 1);
        tl.closeSeam(seam);
        tl.reanchorAfterJoin(left.getId(), right.getId());
    }

    public void undo() {
        tl.addClip(seam + 1, right);
        left.setOutPointMs(leftOut);
        keys.restore(left);
        left.setMasterFadeOutMs(fadeOut);
        left.setRemovedSpans(struck);
        left.setLoopAfterMs(loopAfter);
        tl.restoreTransitions(transitions);
        for (Map.Entry<TextOverlayItem, Long> t : titles.entrySet()) {
            if (left.getId().equals(t.getKey().getHostClipId())) t.getKey().setHostAnchor(right.getId(), t.getValue());
        }
    }
}
