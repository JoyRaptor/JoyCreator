package com.fadcam.ui.player.edit;

/**
 * The name of a player-toolkit copy (PTK-1, owner 12-17): the source's name, " - ", what was done, and the copy's
 * ending: {@code holiday.mp4} trimmed is {@code holiday - trimmed.mp4}, then made black and white
 * {@code holiday - trimmed - B&W.mp4}. Doing the same thing twice in a row does not say it twice (the folder adds
 * " 2"). Pure; the folder still makes the name unique and safe.
 */
public final class CopyNames {

    /** Names stay readable in a list. */
    static final int MAX_BASE = 90;

    private CopyNames() {}

    public static String of(String sourceName, String tag, String ext) {
        String base = stripEnding(sourceName == null ? "" : sourceName.trim());
        if (base.isEmpty()) base = "Video";
        String add = " - " + tag;
        if (base.endsWith(add)) base = base.substring(0, base.length() - add.length());
        // too long: the start (which file) and the newest step (what it is now) are what you read
        if (base.length() + add.length() > MAX_BASE) base = base.substring(0, Math.max(1, MAX_BASE - add.length())).trim();
        return base + add + "." + ext;
    }

    /** "holiday.mp4" is "holiday"; a name with no ending stays as it is. */
    static String stripEnding(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || name.length() - dot > 6) return name;
        for (int i = dot + 1; i < name.length(); i++) if (!Character.isLetterOrDigit(name.charAt(i))) return name;
        return name.substring(0, dot);
    }
}
