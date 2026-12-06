package com.fadcam.ui.lobby.hero;

import com.fadcam.joyfolder.HeroClipName;

import java.io.File;

/**
 * The hero clip's file beside a still (HERO-1). Plain {@link File}s only, so it is tested on a plain JVM.
 *
 * <p>A room writes the clip under a temporary name and renames it when it is whole ({@link #partFor}), so the lobby
 * never plays a half-written file; an empty file is no clip.</p>
 */
public final class HeroFiles {

    /** The biggest clip the lobby will play: a few seconds at card size is about 1-3 MB. */
    public static final long MAX_BYTES = 24L * 1024 * 1024;

    private HeroFiles() {}

    /** Where the clip for {@code still} goes (it may not exist yet). */
    public static File clipFor(File still) {
        return new File(still.getParentFile(), HeroClipName.forStill(still.getName()));
    }

    /** The clip being written for {@code still}: renamed to {@link #clipFor} once whole. */
    public static File partFor(File still) {
        return new File(clipFor(still).getPath() + ".part");
    }

    /** The clip beside the still, or null when there is none worth playing. */
    public static File clipBeside(String stillPath) {
        if (stillPath == null || stillPath.isEmpty() || stillPath.contains("://")) return null;
        File clip = clipFor(new File(stillPath));
        long n = clip.length();   // 0 when missing
        return n > 0 && n <= MAX_BYTES && clip.isFile() ? clip : null;
    }

    /** Move a finished part into place (replacing an older clip). True when the clip is now there. */
    public static boolean publish(File part, File clip) {
        if (!part.isFile() || part.length() == 0) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        clip.delete();
        if (part.renameTo(clip)) return true;
        //noinspection ResultOfMethodCallIgnored
        part.delete();
        return false;
    }

    /** The still is going: its clip (and any half-written one) goes with it. */
    public static void deleteBeside(File still) {
        //noinspection ResultOfMethodCallIgnored
        clipFor(still).delete();
        //noinspection ResultOfMethodCallIgnored
        partFor(still).delete();
    }
}
