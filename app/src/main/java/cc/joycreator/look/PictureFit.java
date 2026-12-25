package cc.joycreator.look;

/**
 * Where a picture stands in its room, as plain sums: whole and in the middle, or up to five times that about the fingers.
 * A side larger than the room never leaves a gap; a side that fits stays in the middle.
 */
public final class PictureFit {
    static final float MOST = 5f;
    private static final float CLOSE = 2.5f;

    /** What to draw with: the size, then the left and top edge. */
    public float scale = 1f, x, y;

    private float roomW, roomH, pictureW, pictureH;

    /** The room or the picture changed: whole again. */
    public void sizes(float roomW, float roomH, float pictureW, float pictureH) {
        this.roomW = roomW;
        this.roomH = roomH;
        this.pictureW = pictureW;
        this.pictureH = pictureH;
        whole();
    }

    private boolean ready() { return roomW > 0 && roomH > 0 && pictureW > 0 && pictureH > 0; }

    private float wholeScale() { return Math.min(roomW / pictureW, roomH / pictureH); }

    public void whole() {
        if (!ready()) return;
        scale = wholeScale();
        settle();
    }

    /** How many times larger than whole. */
    public float times() { return ready() ? scale / wholeScale() : 1f; }

    public boolean zoomed() { return times() > 1.01f; }

    public void zoomBy(float by, float atX, float atY) {
        if (ready()) zoomTo(times() * by, atX, atY);
    }

    private void zoomTo(float times, float atX, float atY) {
        float to = wholeScale() * Math.max(1f, Math.min(MOST, times));
        x = atX - (atX - x) * to / scale;
        y = atY - (atY - y) * to / scale;
        scale = to;
        settle();
    }

    public void panBy(float dx, float dy) {
        if (!ready()) return;
        x += dx;
        y += dy;
        settle();
    }

    /** Whole: close to where the finger is. Close: whole. */
    public void doubleTap(float atX, float atY) {
        if (!ready()) return;
        if (zoomed()) whole();
        else zoomTo(CLOSE, atX, atY);
    }

    private void settle() {
        x = edge(x, roomW, pictureW * scale);
        y = edge(y, roomH, pictureH * scale);
    }

    private static float edge(float at, float room, float side) {
        return side <= room ? (room - side) / 2f : Math.max(room - side, Math.min(0f, at));
    }

    /** A finger that pulled a whole picture this far lets go: is that "put it away"? */
    public static boolean putAway(float dx, float dy, float roomH) {
        return dy > roomH * 0.12f && dy > Math.abs(dx) * 1.5f;
    }
}
