package cc.joycreator.foldergone;

import com.fadcam.joyfolder.JoyFolder;

import java.util.Arrays;
import java.util.List;

/** What is deleted from the synced folder goes to the Trash (tasks/specs/FOLDER_DELETE.md). Not built yet: it finds nothing. */
public final class GonePass {

    /** The folder has to be this long without a change by anybody else before a missing file is a deleted one. */
    public static final long STILL_MS = 10 * 60_000L;
    /** More files than this are not trashed without asking. */
    public static final int HANDFUL = 10;

    /** What one look came to. */
    public static final class Outcome {
        /** Items that went to the Trash. */
        public int trashed;
        /** Items changed here since, whose copy was written again. */
        public int written;
        /** Items found under another name or in another place. */
        public int moved;
        /** Items that could not be put into the Trash now; they are where they were. */
        public int failed;
        /** The person has to be asked: so many items, so many files. 0: nothing to ask. */
        public int askItems, askFiles;
        /** Look again after so many milliseconds; -1: no need. */
        public long again = -1;
    }

    private final Mirrored notes;
    private final List<Shelf> shelves;

    public GonePass(Mirrored notes, Shelf... shelves) {
        this.notes = notes;
        this.shelves = Arrays.asList(shelves);
    }

    public Outcome look(JoyFolder jf, long elapsed, long now) {
        return new Outcome();
    }

    /** The person's answer to {@link Outcome#askItems}: all of those into the Trash, or all back into the folder. */
    public Outcome answer(JoyFolder jf, boolean toTrash, long now) {
        return new Outcome();
    }
}
