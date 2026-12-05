package com.fadcam.ui.faditor.sprite;

/**
 * The finger maths behind "drag a number to change it": how many whole steps a drag has
 * travelled, in either direction, in either axis.
 *
 * <p>Pure Java so it can be tested off the phone. The view that owns it ({@code NumPill} in
 * SpriteLab) feeds it raw screen coordinates and applies the steps it hands back.</p>
 *
 * <ul>
 *   <li><b>Both axes.</b> Right or UP makes the number bigger; left or down makes it smaller.
 *   The first clear movement (past {@code slopPx}) picks the axis, and the rest of the gesture
 *   reads only that axis, so a wobbly vertical drag does not pick up sideways noise.</li>
 *   <li><b>Continuous.</b> Steps are counted from where the finger went down, not from the
 *   last step, so no sub-step movement is ever thrown away: slow drags and fast drags land on
 *   the same number for the same distance.</li>
 *   <li><b>No dead zone at a limit.</b> {@link #move} returns the steps since the last call, so
 *   the owner adds them to the CURRENT value. A number pinned at its minimum starts climbing the
 *   moment the finger turns round, instead of first paying back the distance spent past the
 *   limit.</li>
 * </ul>
 */
public final class ValueScrub {
    public static final int AXIS_NONE = 0, AXIS_X = 1, AXIS_Y = 2;

    private final float pxPerStep;
    private final float slopPx;
    private float downX, downY;
    private int axis = AXIS_NONE;
    private int applied;
    private boolean down;

    /**
     * @param pxPerStep finger travel, in pixels, for one step of the value
     * @param slopPx    travel before the drag counts at all (a tap's wobble stays a tap)
     */
    public ValueScrub(float pxPerStep, float slopPx) {
        this.pxPerStep = Math.max(1f, pxPerStep);
        this.slopPx = Math.max(0f, slopPx);
    }

    /** The finger went down here. Forgets any earlier gesture. */
    public void down(float x, float y) {
        downX = x;
        downY = y;
        axis = AXIS_NONE;
        applied = 0;
        down = true;
    }

    /**
     * The finger is now here.
     *
     * @return whole steps to ADD to the value since the previous call (negative = smaller)
     */
    public int move(float x, float y) {
        if (!down) return 0;
        float dx = x - downX;
        float dy = downY - y;          // screen y grows downward; up means bigger
        if (axis == AXIS_NONE) {
            if (Math.abs(dx) < slopPx && Math.abs(dy) < slopPx) return 0;
            axis = Math.abs(dy) > Math.abs(dx) ? AXIS_Y : AXIS_X;
        }
        float travel = axis == AXIS_X ? dx : dy;
        int total = Math.round(travel / pxPerStep);
        int steps = total - applied;
        applied = total;
        return steps;
    }

    /** The finger came off (or the gesture was taken away). */
    public void up() { down = false; }

    /** True once the finger has travelled far enough to be a drag rather than a tap. */
    public boolean dragged() { return axis != AXIS_NONE; }

    /** Which axis this gesture locked to: {@link #AXIS_X}, {@link #AXIS_Y} or none yet. */
    public int axis() { return axis; }

    public boolean isDown() { return down; }
}
