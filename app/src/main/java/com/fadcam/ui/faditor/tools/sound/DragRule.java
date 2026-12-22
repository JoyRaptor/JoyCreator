package com.fadcam.ui.faditor.tools.sound;

/** GEN-1: where a carried card lands. No Android, so PreviewTapeTest checks it. */
final class DragRule {
    private DragRule() {}

    /** Where the card would land when carried {@code dy}: past the middle of a neighbour takes its place. */
    static int landing(int index, float dy, int[] heights) {
        int to = index;
        if (dy > 0) for (float gone = 0; to + 1 < heights.length && dy > gone + heights[to + 1] / 2f; to++) gone += heights[to + 1];
        else for (float gone = 0; to > 0 && -dy > gone + heights[to - 1] / 2f; to--) gone += heights[to - 1];
        return to;
    }
}
