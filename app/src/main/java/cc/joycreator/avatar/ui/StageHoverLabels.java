package cc.joycreator.avatar.ui;

/**
 * HOV-b (12-18): what a pen or mouse hovering over a handle on the Avatar stage is told. Words only (tested without a
 * screen); {@link StageView} finds the handle under the pointer.
 */
public final class StageHoverLabels {
    private StageHoverLabels() {}

    public static final String MOVE = "Move: drag to move this part";
    public static final String CORNER = "Corner: drag to resize this part";
    public static final String TURN = "Turn: drag round to rotate this part";
    public static final String FLIP = "Flip: tap to bend this joint the other way";
    public static final String PIN = "Pin: drag to move it";

    /** The label for a dot of this kind ({@link StageView.Dot#kind}), glyph and name pill. */
    public static String forDot(String kind, int glyph, String name) {
        if (glyph == 1)   // StageView.Dot.TURN_OVER (kept plain so the words test needs no Android)
            return FLIP;
        if ("move".equals(kind)) return MOVE;
        if ("corner".equals(kind)) return CORNER;
        if ("turn".equals(kind)) return TURN;
        if ("pivot".equals(kind)) return "Turns about " + (name == null ? "here" : name) + ": drag to move the point it turns around";
        if (name != null && !name.isEmpty() && !name.matches("\\d+")) return name + " pin: drag to pose";
        return PIN;
    }
}
