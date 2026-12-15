package com.fadcam.ui.faditor.timeline;

/**
 * Which object the dotted cut line on the playhead marks (STU-8q), in the order the Cut button resolves its target:
 * a selected layer item (picture-in-picture, sound clip, text, sprite, adjustment layer) first, the film clip only
 * when no layer item is selected. Plain Java.
 */
public final class SliceTarget {
    private SliceTarget() {}

    public static final int NONE = 0;
    public static final int FILM = 1;
    public static final int LAYER = 2;

    /**
     * @param layerSelected whether a layer item holds the selection
     * @param itemStartMs   the layer item's start on the timeline
     * @param itemEndMs     the layer item's end on the timeline (exclusive)
     * @param playheadMs    where the playhead is
     * @param filmIndex     the film clip index kept as the film fallback (&gt;= 0 when there is one)
     */
    public static int mark(boolean layerSelected, long itemStartMs, long itemEndMs, long playheadMs, int filmIndex) {
        if (layerSelected) {
            return playheadMs >= itemStartMs && playheadMs < itemEndMs ? LAYER : NONE;
        }
        return filmIndex >= 0 ? FILM : NONE;
    }
}
