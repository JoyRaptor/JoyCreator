package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** One kind of work the app holds and copies into the Joy Creator folder: drawings, projects, presets. Folder thread. */
public interface Shelf {

    /** One item the app holds. */
    final class Thing {
        /** How the app knows it. */
        public final String key;
        /** The id its file in the folder carries too; null when that says nothing, and it is known by its contents only. */
        public final String id;
        /** Where the app last had its copy in the folder, or null. */
        public final String place;

        public Thing(String key, String id, String place) {
            this.key = key;
            this.id = id;
            this.place = place;
        }
    }

    /** What an item and its copy in the folder say while the two are in step. */
    final class Step {
        /** The app's own copy, as {@link #says} gives it. */
        public final String says;
        /** The file in the folder, as {@link #saysIn} gives it. */
        public final String file;

        public Step(String says, String file) {
            this.says = says;
            this.file = file;
        }
    }

    String kind();

    /** Everything of this kind the app holds; null when that can't be told now. */
    List<Thing> things(JoyFolder jf) throws IOException;

    /** Could a file of this name be one of these? */
    boolean holds(String path);

    /** The id inside a folder file; null when it can't be read. */
    String idIn(JoyFolder jf, String path);

    /** What a file in the folder (or its Trash) says; null when it can't be read. */
    String saysIn(JoyFolder jf, String path);

    /** True when two files that say the same are of one size, so that only those need to be read. */
    default boolean sameSize() {
        return true;
    }

    /** The two when the app's copy and {@code item} are in step; null when they are not, or that can't be told. */
    Step inStep(JoyFolder jf, Thing t, FolderIndex.Item item);

    /** The date of the copy the app last wrote or read; -1 when that is not known. */
    default long copiedAt(Thing t) {
        return -1;
    }

    /** The same for the copy in this very folder; -1 also when none was ever seen in it. */
    default long copiedAt(JoyFolder jf, Thing t) {
        return copiedAt(t);
    }

    /** Was the item certainly worked on since its copy in this very folder was last written or read? That work is not in what was deleted. */
    default boolean changedSinceCopy(JoyFolder jf, Thing t) {
        return false;
    }

    /** What the app's own copy says now; null when it can't be read. */
    String says(Thing t);

    /** The other files of the folder that the copy at {@code path} uses. */
    default Collection<String> uses(JoyFolder jf, String path) {
        return Collections.emptyList();
    }

    /** Open on a screen, or used by a job: it is not to be touched now. */
    boolean busy(Thing t);

    /** Its copy is at {@code path} now (moved or renamed). The key it has from now on. */
    String moved(JoyFolder jf, Thing t, String path) throws IOException;

    /**
     * Put a copy into the folder's Trash, as if it had been deleted from {@code from}. Returns only when it is whole there: its name
     * in the Trash.
     */
    String trash(JoyFolder jf, Thing t, String from, long now) throws IOException;

    /**
     * It is safe in the Trash, as {@code trashName}: out of the app, unless it says something else than {@code says} by now (that
     * throws).
     */
    void takeOut(JoyFolder jf, Thing t, String says, String trashName) throws IOException;

    /** What the app wrote down of a copy before there were notes ({@link Mirrored#first}). */
    final class Before {
        final Thing thing;
        final String place, says, file;
        final long size, modified;
        final Collection<String> uses;

        /** @param modified the file's date in the folder; -1 when that was never written down */
        public Before(Thing thing, String place, String says, String file, long size, long modified, Collection<String> uses) {
            this.thing = thing;
            this.place = place;
            this.says = says;
            this.file = file;
            this.size = size;
            this.modified = modified;
            this.uses = uses;
        }
    }

    /**
     * What the app knew of {@code t}'s copy before there were notes; null when it wrote nothing down, or has changed the item since.
     * Asked only for an item whose copy is not in its place.
     */
    default Before before(JoyFolder jf, Thing t) throws IOException {
        return null;
    }

    /** Write its copy into the folder again. */
    void putBack(JoyFolder jf, Thing t) throws IOException;
}
