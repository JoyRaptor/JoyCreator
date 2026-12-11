package com.fadcam.ui.dialogkit;

/**
 * THE DIALOG KIT'S ARITHMETIC (UI-DIALOGS §K), in dp, with no Android in it so a plain JVM test can prove it.
 *
 * <p>Every number here is one of the owner's locked picks (12-04) or the options page's own CSS
 * ({@code tasks/design/DIALOG-redesign-options.html}). The views only convert dp to pixels and ask this class
 * where things go, so the rules below hold on every screen:</p>
 * <ul>
 *   <li>the gap between two slanted buttons is the same at any lean, measured across the seam;</li>
 *   <li>Joybot never sits in front of words, an icon or a button;</li>
 *   <li>the one menu row beside him moves its icon and word {@link #DELETE_IN} further in.</li>
 * </ul>
 */
public final class DialogGeometry {

    private DialogGeometry() { }

    // ── his locked picks (12-04) ───────────────────────────────────────────
    public static final float ROUND_OVER = 6.5f;
    public static final float LEAN = 14f;
    public static final float GAP = 10f;
    public static final float DELETE_IN = 34f;
    /** Joybot "M". Kept on every screen. */
    public static final float JOYBOT = 104f;
    /** Joybot beside a menu (pose table: "checklists, small (84 dp)"). */
    public static final float JOYBOT_MENU = 84f;
    /** Joybot at the start of a banner (page: toast bot 58 px). */
    public static final float JOYBOT_BANNER = 58f;

    // ── the card (page CSS .dlg, .hd, .bd, .b) ─────────────────────────────
    public static final float CARD_RADIUS = 18f;
    public static final float CARD_PAD = 14f;
    public static final float BUTTON_H = 42f;
    public static final float BUTTON_MIN_W = 84f;
    /** Words keep clear of the slanted ends: lean + 8 dp each side (§K long labels). */
    public static final float LABEL_CLEAR = 8f;
    public static final float BODY_GAP = 12f;
    /**
     * No keyline (owner, 12-04 night): the card's edge is the glass plus a soft drop shadow, JoyBrush's panel
     * shadow (blur = drop, 60% black) kept small. EDGE is the room around the wall that the shadow draws in;
     * it stays 3 dp, the old 2 dp gap + 1 dp keyline, so nothing measured against the card moves.
     */
    public static final float SHADOW_BLUR = 2f, SHADOW_DROP = 1f, EDGE = 3f;
    public static final float TAB_W = 132f, TAB_H = 9f, TAB_LEAN = 8f, TAB_LEFT = 18f, TAB_RISE = 7f;
    public static final float X_TAP = 36f, X_SEE = 18f;
    /** His idle float, either way (JoybotView's hover plus the page's 4 px bob): the margin every clearance keeps. */
    public static final float HOVER = 4f;

    /**
     * Where he can be drawn inside his view, as fractions of its size (l, t, r, b), for the corner seat. Measured on
     * the cloud emulator 12-04 (DialogBench, every corner kind): JoybotView fits his body to the whole view and his
     * acts move him (the idea act's bulb reached .45 of his height above the view; delete holds the bin out to the right),
     * so the envelope is the view's width and from a third above it to his thruster tip. Not the cell's
     * {@code acts.json} focus: the first build used that and he covered words.
     */
    public static final float[] ENVELOPE = {0.00f, -0.45f, 1.00f, 0.75f};
    /** The same for the under seat, where he plays {@code talk} (no hop): his head stays near the view's top. */
    public static final float[] ENVELOPE_UNDER = {0.10f, -0.05f, 0.90f, 0.75f};

    // ── slanted seams ──────────────────────────────────────────────────────

    /**
     * How far a slanted button slides back under its left neighbour so the clear gap across the seam is
     * {@code gap}. Two parallel edges leaning {@code lean} over height {@code h} are {@code gap} apart (measured
     * square to the edges) when their horizontal offset is {@code gap * sqrt(h² + lean²) / h}; the buttons
     * butt by the lean first, so the overlap is the lean minus that (§K: overlap = lean − gap × √(h² + lean²) / h).
     */
    public static float seamOverlap(float h, float lean, float gap) {
        if (h <= 0f) return 0f;
        return lean - gap * (float) Math.hypot(h, lean) / h;
    }

    /** The clear gap across a seam, square to the slanted edges, for a given overlap: the inverse of {@link #seamOverlap}. */
    public static float gapAcrossSeam(float h, float lean, float overlap) {
        float horizontal = lean - overlap;
        return horizontal * h / (float) Math.hypot(h, lean);
    }

    /** Horizontal padding each side of a slanted button's words. */
    public static float labelPad(float lean) { return lean + LABEL_CLEAR; }

    /** What a row of slanted buttons does with long labels (§K): fits, shrinks the words, or stacks. */
    public enum RowFit { FITS, SHRINK, STACK }

    /**
     * @param wordWidths14 each button's words (and icon) at 14 sp, in dp
     * @param wordWidths12 the same at 12 sp (the shrink floor)
     * @param room         the width the row may use
     */
    public static RowFit fit(float[] wordWidths14, float[] wordWidths12, float room, float h, float lean, float gap) {
        if (rowWidth(wordWidths14, h, lean, gap) <= room) return RowFit.FITS;
        if (rowWidth(wordWidths12, h, lean, gap) <= room) return RowFit.SHRINK;
        return RowFit.STACK;
    }

    /** The whole row's width: each button is its words plus padding (never under the minimum), less the overlaps. */
    public static float rowWidth(float[] words, float h, float lean, float gap) {
        float w = 0f;
        for (float t : words) w += buttonWidth(t, lean, words.length == 1);
        return w - Math.max(0, words.length - 1) * seamOverlap(h, lean, gap);
    }

    public static float buttonWidth(float words, float lean, boolean pill) {
        float pad = pill ? 18f : labelPad(lean);
        return Math.max(BUTTON_MIN_W, words + 2f * pad);
    }

    // ── where the card sits on each screen (§K screen shapes) ──────────────

    /** Card left, width and distance from the bottom, in dp, for a window of {@code w} by {@code h} dp. */
    public static float[] cardPlacement(float w, float h) {
        if (w > h && h <= 500f) {                       // a phone held sideways
            float cw = Math.min(420f, w - 24f);
            return new float[] {(w - cw) / 2f, cw, 10f};
        }
        if (w >= 600f) {                                // a tablet, or desktop mode
            return new float[] {(w - 440f) / 2f, 440f, 44f};
        }
        return new float[] {12f, w - 24f, 16f};          // a phone held upright
    }

    /** Corner seat: how far below the card his thruster can reach, so the card sits at least that high (2 dp spare). */
    public static float cornerHang(float s) { return body(cornerCell(s))[3] + 2f; }

    /** Yes/no: the card rises to make room for Joybot under it (page .dlg.ynd: s × .92 + 4). */
    public static float underRise(float s) { return s * 0.92f + 4f; }

    // ── Joybot beside the words ────────────────────────────────────────────

    /** His view, relative to the card's bottom-left corner (x right, y DOWN), for the corner seat: left −.2 s, top −.4 s. */
    public static float[] cornerCell(float s) {
        float left = -0.20f * s;
        float top = -0.40f * s;                          // his envelope's top then sits .75 s above the card's bottom
        return new float[] {left, top, left + s, top + s};
    }

    /** His view for the under seat (yes/no), relative to the card's bottom-left: centred, just under the card. */
    public static float[] underCell(float s, float cardW) {
        float left = cardW / 2f - s / 2f;
        float top = 0.02f * s;
        return new float[] {left, top, left + s, top + s};
    }

    /** Everywhere he may be drawn from a view at {@code cell} (corner seat), grown by his hover either way. */
    public static float[] body(float[] cell) { return within(cell, ENVELOPE); }

    /** The same for the under seat. */
    public static float[] bodyUnder(float[] cell) { return within(cell, ENVELOPE_UNDER); }

    private static float[] within(float[] cell, float[] e) {
        float s = cell[2] - cell[0];
        return new float[] {cell[0] + e[0] * s, cell[1] + e[1] * s - HOVER, cell[0] + e[2] * s, cell[1] + e[3] * s + HOVER};
    }

    /**
     * How far the button row starts in from the card's padding so his body clears it (corner seat). The page used
     * .62 s; this is what that number was standing in for: his body's right edge plus a small breath.
     */
    public static float cornerRowInset(float s) {
        float right = body(cornerCell(s))[2];             // relative to the card's left edge
        return Math.max(0f, right + 6f - CARD_PAD);
    }

    /**
     * Extra space under the words, beyond the usual {@link #BODY_GAP}, so his head stays below the last line, for
     * the corner seat. {@code rowTop} is the button row's top, measured up from the card's bottom.
     */
    public static float cornerWordsLift(float s, float rowTop) {
        float headUp = -body(cornerCell(s))[1];          // how far above the card's bottom his head reaches
        return Math.max(0f, headUp + 2f - (rowTop + BODY_GAP));
    }

    // ── the banner / toast (JoyBanner): Joybot at its start ────────────────

    /** The banner row's padding, left and right, and Joybot's margins in it (start, top, end, bottom), all dp. */
    public static final float BANNER_PAD_L = 14f, BANNER_PAD_R = 8f;
    public static final float BANNER_BOT_START = -10f, BANNER_BOT_TOP = -22f, BANNER_BOT_BOTTOM = -12f;
    /** The card's inner width a banner's row is given (JoyBanner maxW less the card's own padding). */
    public static final float BANNER_INNER_W = 300f;

    /** Joybot's right edge in the banner row, from the row's left edge: his view's left plus his envelope's right (his body is the whole view's width). */
    public static float bannerBotRight() {
        float left = BANNER_PAD_L + BANNER_BOT_START;
        return left + ENVELOPE[2] * JOYBOT_BANNER;
    }

    /** The banner's margin after Joybot: the words begin one {@link #ROW_BREATH} past his body, never under it. */
    public static float bannerBotEnd() {
        return bannerBotRight() + ROW_BREATH - (BANNER_PAD_L + BANNER_BOT_START + JOYBOT_BANNER);
    }

    /** Where the banner's words start, from the row's left edge: his view, plus the margin after him. */
    public static float bannerTextStart() {
        return BANNER_PAD_L + BANNER_BOT_START + JOYBOT_BANNER + bannerBotEnd();
    }

    /**
     * Joybot's body in a banner row {l, t, r, b} (row's left, row's top), for words {@code textH} dp tall: the row is
     * centred on its tallest child, and his margin box (view less his negative margins) is centred in it.
     */
    public static float[] bannerBody(float textH) {
        float boxH = JOYBOT_BANNER + BANNER_BOT_TOP + BANNER_BOT_BOTTOM;
        float rowH = Math.max(textH, boxH);
        float viewTop = (rowH - boxH) / 2f + BANNER_BOT_TOP;
        float left = BANNER_PAD_L + BANNER_BOT_START;
        float s = JOYBOT_BANNER;
        return new float[] {left + ENVELOPE[0] * s, viewTop + ENVELOPE[1] * s - HOVER, left + ENVELOPE[2] * s, viewTop + ENVELOPE[3] * s + HOVER};
    }

    /** The banner's words {l, t, r, b} for {@code textW} by {@code textH} dp of them (no wider than the row leaves). */
    public static float[] bannerWords(float textW, float textH, boolean withAction) {
        float boxH = JOYBOT_BANNER + BANNER_BOT_TOP + BANNER_BOT_BOTTOM;
        float rowH = Math.max(textH, boxH);
        float left = bannerTextStart();
        float room = BANNER_INNER_W - BANNER_PAD_R - left - (withAction ? 90f : 0f);
        float top = (rowH - textH) / 2f;
        return new float[] {left, top, left + Math.min(textW, room), top + textH};
    }

    /** True when two rectangles {l, t, r, b} share any area. */
    public static boolean overlaps(float[] a, float[] b) {
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }

    /** List and menu rows (owner 12-04): grey tiles that are FULL pills, 44 dp tall, radius half the height. */
    public static final float ROW_H = 44f;

    public static float rowRadius(float rowH) { return rowH / 2f; }

    /** Start of a menu row's icon: 12 dp, plus {@link #DELETE_IN} for the one row beside him. */
    public static float rowIconStart(boolean besideJoybot) { return 12f + (besideJoybot ? DELETE_IN : 0f); }

    /** Rows sit 4 dp apart; words start 14 dp in (page CSS .ls, .li). */
    public static final float ROW_GAP = 4f, ROW_START = 14f;
    /** A corner radius past any row's half height: GradientDrawable clamps it, so every row is a full pill. */
    public static final float PILL = 1000f;
    /** Breath between his body and the first letter of a row beside him. */
    public static final float ROW_BREATH = 4f;

    /**
     * His reach beside a menu ({@code checklists}, 84 dp), as fractions of his view like {@link #ENVELOPE}.
     * Measured 12-04 on the cloud emulator (run 47430880662, phone and tablet: nine frames over 3.2 s, every pixel
     * that moved): within the bottom row's height he reaches 62.5 dp right of the card's edge, and his head at most
     * 37.6 dp above the card's bottom (not the corner envelope's 75, which allows for the idea act's bulb). So the
     * right edge is .95 (63 dp) and the top .08 above the view (44 dp with hover): only the bottom row is beside him.
     */
    public static final float[] ENVELOPE_MENU = {0.00f, -0.08f, 0.95f, 0.75f};

    /** His body beside a menu, relative to the card's bottom-left (same view as the corner seat). */
    public static float[] bodyMenu(float s) { return within(cornerCell(s), ENVELOPE_MENU); }

    /** How far above the card's bottom his head reaches beside a menu: rows lower than this are beside him. */
    public static float menuReachUp(float s) { return -bodyMenu(s)[1]; }

    /**
     * Where a beside-row's words start, from the row's own start (the row starts at {@link #CARD_PAD}): never less
     * than the owner's page value (12 + {@link #DELETE_IN}), and as far as it takes to clear his body.
     */
    public static float menuWordsStart(float s) {
        return Math.max(12f + DELETE_IN, bodyMenu(s)[2] + ROW_BREATH - CARD_PAD);
    }

    /** The move-in itself, comparable to the owner's 34 dp: the beside-row's start less the page's 12 dp. */
    public static float menuRowIn(float s) { return menuWordsStart(s) - 12f; }

    /**
     * Pixels of a view's bottom that the keyboard and bars hide, all values on screen. Android pans a window to keep
     * the cursor in sight, which moves {@code viewTop} and {@code windowTop} up together; the answer is for the
     * window back at {@code restTop}, or the sheet would rise by too little and stay panned.
     */
    public static int coveredPx(int viewTop, int windowTop, int restTop, int height, int visibleBottom) {
        return Math.max(0, viewTop + Math.max(0, restTop - windowTop) + height - visibleBottom);
    }
}
