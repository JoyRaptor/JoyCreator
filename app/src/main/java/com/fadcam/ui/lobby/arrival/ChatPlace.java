package com.fadcam.ui.lobby.arrival;

/**
 * Where Joybot's chat stands (TAB-1 K7, the owner's 11-15 panel rule).
 *
 * <ul>
 *   <li>A phone held upright (under 600 dp wide) is never touched: the full screen, or the card that
 *       phone's own switch asks for.</li>
 *   <li>A wider window gets a panel. Sideways: 360 dp, full height, at the right (the left for left
 *       hands, the same switch as Studio's drawers).</li>
 *   <li>Upright, the project's shape against the window's shape decides: a wide or square piece
 *       leaves its room below, so the panel stands along the bottom; a tall one leaves it beside.
 *       With no project there is nothing to keep beside, so it stands below and the room keeps its
 *       width.</li>
 *   <li>The floating card of 11-15 stays one setting away.</li>
 * </ul>
 *
 * <p>The picture never shrinks: it slides away as far as its own room allows
 * ({@code DrawerPlace.sidesShift} beside, {@link #lift} above) and the see-through panel overlaps
 * the rest. Pure Java for the JVM harness ({@code tools/jvm-harness/run-chatplace.sh}).
 */
public final class ChatPlace {

    private ChatPlace() {}

    public enum Kind {
        /** The whole screen (the phone). */
        SCREEN,
        /** A floating card the person sizes and places. */
        CARD,
        RIGHT, LEFT, BOTTOM;

        public boolean panel() { return this == RIGHT || this == LEFT || this == BOTTOM; }
    }

    /** Under this a window is a phone held upright. */
    public static final int PHONE_UNDER_DP = 600;
    /** Debug door only (Fold lobby tap bisect, 12-11): true = a panel ignores the navigation bar's strip. */
    public static volatile boolean debugNoNavInset;
    /** Where the floating card started before the panel, kept for the "Floating card" choice. */
    private static final int CARD_FROM_DP = 840;
    /** The panel is a Studio drawer's width. */
    public static final int PANEL_DP = 360;
    /** The share of an upright window a panel along the bottom takes. */
    private static final float BOTTOM_SHARE = .45f;

    /**
     * @param panelStyle    the person's choice for wide windows: side panel (true) or floating card
     * @param phoneCard     the phone's own "a card instead of the full screen" switch
     * @param pictureAspect the open project's width / height; 0 when there is no project
     * @param left          panels on the left, for left hands
     */
    public static Kind choose(boolean panelStyle, boolean phoneCard, int widthDp, int heightDp,
                              float pictureAspect, boolean left) {
        if (widthDp < PHONE_UNDER_DP) return phoneCard ? Kind.CARD : Kind.SCREEN;
        if (!panelStyle) return widthDp >= CARD_FROM_DP || phoneCard ? Kind.CARD : Kind.SCREEN;
        Kind side = left ? Kind.LEFT : Kind.RIGHT;
        if (widthDp > heightDp) return side;
        return pictureAspect > 0f && pictureAspect < 1f ? side : Kind.BOTTOM;
    }

    /**
     * The panel's {left, top, right, bottom} in a window of {@code width} x {@code height} pixels;
     * null for {@link Kind#SCREEN} and {@link Kind#CARD}. {@code panelPx} is {@link #PANEL_DP} in
     * pixels: a panel below is never shorter than that (the keyboard is up) unless the window is.
     */
    public static int[] rect(Kind kind, int width, int height, int panelPx) {
        if (!kind.panel()) return null;
        if (kind == Kind.BOTTOM) {
            int h = Math.min(height, Math.max(panelPx, Math.round(height * BOTTOM_SHARE)));
            return new int[]{0, height - h, width, height};
        }
        int w = Math.min(width, panelPx);
        return kind == Kind.LEFT ? new int[]{0, 0, w, height} : new int[]{width - w, 0, width, height};
    }

    /**
     * How far the picture moves up from a panel below: only as far as it is covered and never past
     * its own room above. Zero or negative, in the slot's pixels.
     *
     * @param panelTop where the panel's top edge falls, measured in the picture's slot
     */
    public static float lift(float panelTop, float pictureTop, float pictureBottom) {
        float slide = Math.min(Math.max(0f, pictureBottom - panelTop), Math.max(0f, pictureTop));
        return slide > 0f ? -slide : 0f;
    }

    /**
     * How far a drawer already standing beside the picture moves in, so the chat is the second panel
     * next to it (pick S7 C). Zero where the window can't hold both, and the chat overlaps it.
     *
     * @param drawerEdge +1 drawer on the right, -1 on the left, 0 dropping down
     */
    public static int drawerInsetDp(Kind chat, int drawerEdge, int widthDp) {
        boolean same = (chat == Kind.RIGHT && drawerEdge > 0) || (chat == Kind.LEFT && drawerEdge < 0);
        return same && widthDp >= CARD_FROM_DP ? PANEL_DP : 0;
    }

    /** A panel beside never gets shorter than this above the keyboard, dp; past it the keyboard overlaps it. */
    public static final int MIN_ABOVE_KEYBOARD_DP = 200;

    /**
     * True when a room that can hold the chat inside itself should (TAB-1 K7b): a docked panel, so the work beside it
     * stays touchable. The full screen and the floating card stay the chat's own screen.
     */
    public static boolean holdInRoom(Kind kind) {
        return kind.panel();
    }

    /**
     * A panel inside a room on a wide window, out of the keyboard's way (the room never resizes for it): a panel
     * beside ends above the keyboard, but keeps at least {@code minPx} (then the keyboard overlaps it); a panel below
     * rides up over the picture, at most to the window's top. {@code r} unchanged when there is no keyboard;
     * null stays null.
     *
     * @param keyboardPx how far the keyboard reaches up from the window's bottom, px
     */
    public static int[] aboveKeyboard(Kind kind, int[] r, int height, int keyboardPx, int minPx) {
        if (r == null || keyboardPx <= 0) return r;
        int top = height - keyboardPx;                       // the keyboard's top edge
        if (r[3] <= top) return r;
        if (kind == Kind.BOTTOM) {
            int up = Math.min(r[3] - top, r[1]);             // ride up, never past the window's top
            return new int[]{r[0], r[1] - up, r[2], r[3] - up};
        }
        int bottom = Math.max(top, Math.min(r[3], r[1] + minPx));
        return new int[]{r[0], r[1], r[2], bottom};
    }

    /**
     * A panel kept out of the window's edge strips (a hidden navigation bar's place, px). Across, a panel touching one
     * side slides in and keeps its width; one spanning both narrows. Up and down the same. Null stays null.
     */
    public static int[] inside(int[] r, int width, int height, int left, int top, int right, int bottom) {
        if (r == null) return null;
        if (debugNoNavInset) return r;
        int[] x = edges(r[0], r[2], width, left, right);
        int[] y = edges(r[1], r[3], height, top, bottom);
        return new int[]{x[0], y[0], x[1], y[1]};
    }

    /**
     * How a room holding the chat inside itself (TAB-1 K7b) makes room for a panel beside it: {left, top, right, bottom}
     * px to keep its tools clear of {@code panel}, so everything in it stays seen and touchable. Only beside, and only
     * where at least {@code minWorkPx} of the room is left; a panel below, or a window too narrow, overlaps as it did
     * (the owner's rule: never squeeze the picture, overlap where there is no room). {@code panel} is in the room's
     * pixels, null for no panel.
     */
    public static int[] roomInsets(Kind kind, int[] panel, int roomW, int roomH, int minWorkPx) {
        int[] none = {0, 0, 0, 0};
        if (panel == null || kind == null) return none;
        if (kind == Kind.RIGHT) {
            int cover = roomW - panel[0];
            return cover > 0 && panel[0] >= minWorkPx ? new int[]{0, 0, cover, 0} : none;
        }
        if (kind == Kind.LEFT) {
            int cover = panel[2];
            return cover > 0 && roomW - cover >= minWorkPx ? new int[]{cover, 0, 0, 0} : none;
        }
        return none;
    }

    private static int[] edges(int a, int b, int size, int startStrip, int endStrip) {
        boolean atStart = a <= 0, atEnd = b >= size;
        if (atStart && atEnd) return new int[]{a + startStrip, b - endStrip};
        if (atEnd) return new int[]{a - endStrip, b - endStrip};
        if (atStart) return new int[]{a + startStrip, b + startStrip};
        return new int[]{a, b};
    }
}
