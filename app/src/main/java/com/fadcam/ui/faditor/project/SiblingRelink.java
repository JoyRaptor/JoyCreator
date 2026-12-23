package com.fadcam.ui.faditor.project;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * After the person relinks one missing clip, where the other missing clips are found: by their file name in the
 * folder the picked file came from. A clip cut from the same file as the pick (a "remuxed_" copy of it, or the same
 * name) takes the pick itself.
 *
 * <p>Clips do not store a fingerprint of their file, so a renamed file is not found this way; the person picks it.
 * (Until 12-11 a "hash" step compared the folder's files with the picked file, which always matched the picked file
 * itself, so every other missing clip with no name match was pointed at the pick.)</p>
 */
public final class SiblingRelink {

    private SiblingRelink() {}

    /** What a missing clip resolves to: the pick itself, or another file in its folder. */
    public static final class Match {
        public final boolean samePick;
        @Nullable public final File file;
        private Match(boolean samePick, @Nullable File file) { this.samePick = samePick; this.file = file; }
    }

    @NonNull static String clean(@NonNull String name) { return name.replaceFirst("(?i)^remuxed_", ""); }

    /**
     * @param folder      the picked file's folder, or null when the pick has no file path (a content:// pick)
     * @param missingName the missing clip's original file name
     * @param pickedName  the picked file's name
     * @return the match, or null when nothing in reach is that clip's file
     */
    @Nullable
    public static Match find(@Nullable File folder, @NonNull String missingName, @NonNull String pickedName) {
        boolean samePick = clean(missingName).equals(clean(pickedName));
        if (folder == null || !folder.isDirectory()) return samePick ? new Match(true, null) : null;
        File byName = readable(new File(folder, missingName));
        if (byName != null) return new Match(false, byName);
        if (samePick) return new Match(true, null);
        File byCleanName = readable(new File(folder, clean(missingName)));
        return byCleanName != null ? new Match(false, byCleanName) : null;
    }

    /**
     * The part of the new file a relinked piece plays: the part it played before. A shorter file ends the piece where
     * the file ends; a piece that lay wholly past the new end takes the file's last stretch of the same length (it
     * was clamped to one millisecond, so the piece all but disappeared).
     *
     * @param newDurationMs the new file's length, 0 or less when unknown (then nothing changes)
     * @return {in, out}
     */
    @NonNull
    public static long[] trim(long inMs, long outMs, long newDurationMs) {
        if (newDurationMs <= 0) return new long[]{inMs, outMs};
        if (inMs >= newDurationMs) {
            long length = Math.max(1L, Math.min(outMs - inMs, newDurationMs));
            return new long[]{newDurationMs - length, newDurationMs};
        }
        return new long[]{inMs, Math.min(Math.max(outMs, inMs + 1), newDurationMs)};
    }

    @Nullable private static File readable(@NonNull File f) { return f.isFile() && f.canRead() ? f : null; }
}
