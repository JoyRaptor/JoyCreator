package cc.joycreator.updates;

/** How much of a scrolling page has been seen, 0 to 1. */
public final class ReadProgress {

    private ReadProgress() { }

    public static float fraction(int scrollY, int viewport, int content) {
        if (viewport <= 0 || content <= 0) return 0f;
        if (content <= viewport) return 1f;
        float seen = (scrollY + (float) viewport) / content;
        return Math.max(0f, Math.min(1f, seen));
    }
}
