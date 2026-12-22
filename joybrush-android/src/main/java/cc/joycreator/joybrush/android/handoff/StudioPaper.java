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
}
