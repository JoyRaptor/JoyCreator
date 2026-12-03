package com.fadcam.ui.library;

/**
 * Which copied clip item is a picture. Pure Java so it is tested off the phone; {@link ClipboardPicture} feeds it
 * what Android says about the clipboard, and both the Library's Paste and Studio's "Paste picture" use it.
 */
public final class ClipboardPictureRules {
    private ClipboardPictureRules() {}

    /**
     * @param hasLink    per item: does it carry a link (uri) the phone could read
     * @param itemTypes  per item: the type Android reports for that link, or null when it will not say
     * @param clipMimes  the types the whole clip declares (may be null)
     * @return the index of the first picture item, or -1
     */
    public static int firstPicture(boolean[] hasLink, String[] itemTypes, String[] clipMimes) {
        for (int i = 0; i < hasLink.length; i++) {
            if (!hasLink[i]) continue;
            String type = i < itemTypes.length ? itemTypes[i] : null;
            if (type == null && clipMimes != null) {
                for (String t : clipMimes) {
                    if (t != null && t.startsWith("image/")) { type = t; break; }
                }
            }
            if (type != null && type.startsWith("image/")) return i;
        }
        return -1;
    }
}
