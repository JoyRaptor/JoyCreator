package cc.joycreator.joybrush.android.handoff;

/** Whether JoyBrush's paper goes under a picture sent to Studio. Plain Java, so the PC's round-trip check runs this very rule. */
public final class StudioPaper {
    private StudioPaper() {
    }

    /**
     * As the export setting says, except when the picture goes back in place of the Studio picture layer {@code item}: that
     * layer keeps its see-through parts (the paper made it a solid block over the video).
     */
    public static boolean under(boolean exportSetting, String item) {
        return exportSetting && (item == null || item.isEmpty());
    }

    /** Beside a see-through picture sent to Studio: the same picture on its paper, under this ending. */
    public static final String ON_PAPER = ".jbpaper.png";

    /** Intent extra: "on" or "off" when the person chose the paper for this drawing by hand; absent: Studio decides. */
    public static final String EXTRA_PICK = "joybrush_board_paper_pick";

    /**
     * Which of the two Studio shows first. A choice made by hand wins. Else it goes by where it lands: over a film or a
     * picture it stays see-through (paper would cover the film), onto nothing but black it takes its paper (dark lines
     * would not show). The other is one tap away in Studio either way.
     */
    public static boolean onPaper(String pick, boolean filmOrPictureUnder) {
        if ("on".equals(pick)) return true;
        if ("off".equals(pick)) return false;
        return !filmOrPictureUnder;
    }
}
