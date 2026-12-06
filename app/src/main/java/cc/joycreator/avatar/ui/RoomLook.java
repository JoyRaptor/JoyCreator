package cc.joycreator.avatar.ui;

/**
 * The room's look numbers, one place, taken from the web pilot's css (tools/avatarlab/index.html), in dp / sp as drawn
 * (1 css px = 1 dp on the pilot's 411 px phone). {@code RoomLookTest} reads the pilot's css and fails if one drifts.
 * Pure Java: no Android types, so the host test can load it.
 */
public final class RoomLook {
    private RoomLook() {}

    /** .lab: section label, mono, spaced .1em. */
    public static final float LABEL_SP = 10f;
    public static final float LABEL_SPACING_EM = 0.1f;
    /** .chip: height, side padding, text. */
    public static final int CHIP_H_DP = 32;
    public static final int CHIP_PAD_DP = 12;
    public static final float CHIP_SP = 12.5f;
    /** .sl: label column, value column, row height; label and note text. */
    public static final int SLIDER_LABEL_DP = 104;
    public static final int SLIDER_VALUE_DP = 44;
    public static final int SLIDER_MIN_H_DP = 32;
    public static final float SLIDER_LABEL_SP = 12.5f;
    public static final float SLIDER_VALUE_SP = 11f;
    public static final float NOTE_SP = 12.5f;
    /** .tg: tick box. */
    // Perform (lane C, audit items 30-31): the pilot's .recb ring and .talk button
    public static final int RECORD_DP = 44;
    public static final int TALK_H_DP = 52;
    public static final int TICK_BOX_DP = 22;
    public static final int TICK_RADIUS_DP = 7;
    public static final int TICK_MIN_H_DP = 34;
    public static final float TICK_SP = 12.5f;
    /** #top and #panel. */
    public static final int TOP_BAR_DP = 46;
    /** #top's parts (audit item 5): .ib round button, the name (.name span) and its dot (.name i), Joybot (#bjoy). */
    public static final int TOP_BUTTON_DP = 34;
    public static final float TOP_NAME_SP = 15f;
    public static final int TOP_DOT_DP = 9;
    public static final int TOP_JOYBOT_DP = 40;
    /** #stage::before: the stage's quiet grid (StageGroundGl draws it under the character, audit item 6). */
    public static final int GRID_DP = 32;
    public static final float GRID_ALPHA = 0.16f;
    /** The Menu (audit item 4): #sheet's fill (panel grey at this alpha), the .sc picture card's size and corner. */
    public static final float SHEET_ALPHA = 0.72f;
    /**
     * The sheet's ground where the window cannot blur what is behind it (below Android 12, or blur turned off): the pilot's 72%
     * reads only because its 18 px blur scrambles the words behind; without it the panel's words printed through the menu
     * (emulator pair, 12-05). At 90% a lit chip still printed through on the Note 9 (checklist 19, 12-06: 10% of a cyan chip
     * is 21 levels over the near-black ground, enough to read its words); at 96% it is about 9, the panel's shapes only. Still
     * see-through, never solid. The Joybot sheet shares this ground (RoomMenu.sheetGround).
     */
    public static final float SHEET_ALPHA_NO_BLUR = 0.96f;
    public static final int CARD_W_DP = 96, CARD_H_DP = 124, CARD_RADIUS_DP = 14;
    public static final float PANEL_FRACTION = 0.47f;
    /** .rail button text (the stage row). */
    public static final float RAIL_SP = 12.5f;
}
