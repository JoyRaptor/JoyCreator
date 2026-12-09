package com.fadcam.ui.library;

import com.fadcam.joyfolder.JoyFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Where the project tags live: one readable {@code Tags.json} at the top of the Joy Creator folder, so an
 * uninstall never loses them and a person can open and change them in any editor. Pure Java (the folder
 * core only), tested on a plain JVM against a real folder on disk.
 *
 * <p>Why not a field inside each {@code .joyproject}: that file is written by the Studio's folder copy
 * (StudioMirror) from the app's working copy a few seconds after every save, and the Studio's own model
 * would not carry a field it does not know. A tag set from the Library while the project is open would be
 * wiped by the next save. One file the Library alone writes cannot race the Studio.</p>
 *
 * <p>Folder I/O: call on the folder's one thread ({@code JoyFolderHome.io()}), which also keeps two quick
 * presses from writing over each other.</p>
 */
public final class ProjectTagsFile {

    /** At the top of the folder, beside the person's work. */
    public static final String NAME = "Tags.json";

    /** One change to the tags. Returns true when it changed anything (nothing is written otherwise). */
    public interface Change {
        boolean apply(ProjectTags tags);
    }

    private ProjectTagsFile() {}

    /** True for the tags file itself: the Library and Space leave it out of their lists. */
    public static boolean isTagsFile(String folderPath) {
        return NAME.equalsIgnoreCase(folderPath);
    }

    /** The tags as they are now; none when there is no file. Never throws for a damaged file. */
    public static ProjectTags read(JoyFolder jf) {
        try {
            if (jf.fs.stat(NAME) == null) return ProjectTags.parse(null);
            return ProjectTags.parse(new String(jf.readAll(NAME), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return ProjectTags.parse(null);
        }
    }

    /**
     * Read, change, write back in one step. A file that could not be read (typed by hand and broken) is
     * first put in the Trash as it was, so writing the new one never destroys the person's edits: they can
     * get it back from Recently deleted. Returns the tags after the change.
     */
    public static ProjectTags update(JoyFolder jf, Change change, long now) throws IOException {
        byte[] before = jf.fs.stat(NAME) == null ? null : jf.readAll(NAME);
        ProjectTags tags = ProjectTags.parse(before == null ? null : new String(before, StandardCharsets.UTF_8));
        if (!change.apply(tags)) return tags;
        if (before != null && !tags.readable()) jf.trashCopy(NAME, before, now);
        jf.writeAtomic(NAME, tags.toJson().getBytes(StandardCharsets.UTF_8));
        return tags;
    }
}
