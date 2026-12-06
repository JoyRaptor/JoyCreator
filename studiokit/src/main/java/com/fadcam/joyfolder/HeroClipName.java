package com.fadcam.joyfolder;

/**
 * The lobby hero's clip (HERO-1, owner-approved 12-05): a short muted looping video that sits beside the hero's
 * still with the same base name, {@code hero-1733400000000.jpg} → {@code hero-1733400000000.hero.mp4}. As with
 * {@link SheetName}, the file name is the whole contract: a room that writes a clip beside its still needs no lobby
 * change, and the older moving sheet ({@code .5x4.sprite.webp}) and the still stay beside it as fallbacks.
 *
 * <p>Pure Java (no Android) so it is tested on a plain JVM.</p>
 */
public final class HeroClipName {

    /** What every hero clip's name ends with. */
    public static final String SUFFIX = ".hero.mp4";

    private HeroClipName() {}

    /** "hero-1" → "hero-1.hero.mp4". */
    public static String of(String base) {
        return base + SUFFIX;
    }

    /** The clip's name for a still's file name: "hero-1.jpg" → "hero-1.hero.mp4" (a name without a dot keeps it all). */
    public static String forStill(String stillName) {
        return of(baseOf(stillName));
    }

    /** True when the name is a hero clip's (any case). */
    public static boolean is(String name) {
        return name != null && name.length() > SUFFIX.length()
                && name.regionMatches(true, name.length() - SUFFIX.length(), SUFFIX, 0, SUFFIX.length());
    }

    /** The still's base a clip belongs to ("hero-1.hero.mp4" → "hero-1"), or null when the name is not a clip's. */
    public static String clipBase(String clipName) {
        return is(clipName) ? clipName.substring(0, clipName.length() - SUFFIX.length()) : null;
    }

    /** A file name without its last extension ("hero-1.jpg" → "hero-1"). */
    static String baseOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
