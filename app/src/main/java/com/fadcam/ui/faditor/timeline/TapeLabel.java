package com.fadcam.ui.faditor.timeline;

/**
 * What a timeline tape says about its object (STU-8s, "names are findable"): the person's own name when
 * the object has one, cut to the room the tape has with a trailing ellipsis; otherwise the kind's own
 * label exactly as it was always drawn. Pure Java (no Android) so the harness pins the rule
 * ({@code run-tapelabel.sh}).
 */
public final class TapeLabel {
    private static final String ELLIPSIS = "…";

    private TapeLabel() {}

    /**
     * @param ownName      the person's own name for the object; null, empty or whitespace-only means none
     * @param defaultLabel what the kind shows when there is no name (returned untouched; may be null)
     * @param maxChars     how many characters of a name fit on the tape (counted as whole characters,
     *                     so a letter outside the basic range is never split)
     * @return the text to draw: the trimmed name when it fits, the name cut to {@code maxChars} ending
     *         in an ellipsis when it does not, an empty string when a name has no room at all, or the
     *         default label (or an empty string if that is null) when the object has no name
     */
    public static String show(String ownName, String defaultLabel, int maxChars) {
        String own = ownName == null ? "" : ownName.trim();
        if (own.isEmpty()) return defaultLabel == null ? "" : defaultLabel;
        if (maxChars <= 0) return "";
        int letters = own.codePointCount(0, own.length());
        if (letters <= maxChars) return own;
        if (maxChars == 1) return ELLIPSIS;
        int end = own.offsetByCodePoints(0, maxChars - 1);
        return own.substring(0, end) + ELLIPSIS;
    }
}
