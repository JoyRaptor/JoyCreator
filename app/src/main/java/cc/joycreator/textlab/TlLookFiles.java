package cc.joycreator.textlab;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.Fingerprint;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A person's own looks in {@code Supplies/Looks/} (the owner's supplies rule: the user's copy wins, the factory
 * copy stays in the app, and "back to the original" is one step away):
 *
 * <ul>
 *   <li>{@link #save}: the look as it is now over the one being edited. Their own look is written in place; an edited
 *       built-in becomes their own copy under the same name, marked {@code "replaces": <id>}, which then stands in
 *       the built-in's place on every shelf ({@link #merged}); a pack's look is saved as a new look of their own.</li>
 *   <li>{@link #rename}, {@link #delete} (to the folder's Trash, 30 days), {@link #revert} (their copy of a built-in
 *       to Trash: the original shows again).</li>
 * </ul>
 * Every call is on the folder thread ({@link JoyFolderHome#io()}); each returns a {@link Done} for the person.
 */
public final class TlLookFiles {

    private static final String TAG = "TextLab";
    static final String DIR = "Supplies/" + FileKind.LOOK.suppliesFolder;
    static final String ENDING = ".text.json";
    /** On an own copy of a built-in look: the built-in's id. */
    public static final String REPLACES = "replaces";

    /** What happened, in words for the person; {@code rel} is the look's path when there is one now. */
    public static final class Done {
        @Nullable public final String rel, problem;
        /** After a save: the look as it went into the file. */
        @Nullable final JSONObject wrote;

        Done(@Nullable String rel, @Nullable String problem) {
            this(rel, problem, null);
        }

        Done(@Nullable String rel, @Nullable String problem, @Nullable JSONObject wrote) {
            this.rel = rel;
            this.problem = problem;
            this.wrote = wrote;
        }

        public boolean ok() {
            return problem == null;
        }
    }

    private TlLookFiles() {}

    /**
     * The shelf as a person sees it: built-in looks in order, each replaced in place by their own copy of it; then
     * every other look in the folder (packs, their own).
     */
    @NonNull
    public static List<TextLookShelf.Item> merged(@NonNull List<TextLookShelf.Item> builtIn,
                                                  @NonNull List<TextLookShelf.Item> folder) {
        List<TextLookShelf.Item> out = new ArrayList<>();
        List<TextLookShelf.Item> rest = new ArrayList<>(folder);
        for (TextLookShelf.Item b : builtIn) {
            TextLookShelf.Item mine = null;
            for (TextLookShelf.Item f : rest) {
                if (f.from == TextLookShelf.From.MINE && b.look.optString("id").equals(f.look.optString(REPLACES))) {
                    mine = f;
                    break;
                }
            }
            if (mine != null) rest.remove(mine);
            out.add(mine != null ? mine : b);
        }
        out.addAll(rest);
        return out;
    }

    /** True when this is the person's own copy of a built-in look (it can go back to the original). */
    public static boolean isCopyOfBuiltIn(@NonNull TextLookShelf.Item it) {
        return it.from == TextLookShelf.From.MINE && !it.look.optString(REPLACES).isEmpty();
    }

    /** Save {@code look} (with its words as the sample) over {@code editing}. */
    @WorkerThread
    @NonNull
    public static Done save(@NonNull Context c, @NonNull TextLookShelf.Item editing, @NonNull JSONObject look,
                            @NonNull String words) {
        try {
            JoyFolder jf = folder(c);
            JSONObject out = new JSONObject(look.toString());
            out.put("sample", words);
            String rel;
            if (editing.from == TextLookShelf.From.MINE) {
                // the file keeps its own name, whatever an older copy of the look on screen calls itself
                rel = cc.joycreator.avatar.file.RenamedFiles.now(c, editing.path);
                // (renamed in the Library while it was open here: the file has the name it was given there)
                TlLookIdentity.keep(out, rel.equals(editing.path) ? editing.look : new JSONObject(new String(jf.readAll(rel), StandardCharsets.UTF_8)));
            } else if (editing.from == TextLookShelf.From.BUILT_IN) {
                out.put(REPLACES, look.optString("id", editing.look.optString("id")));
                out.put("name", editing.name);
                rel = Placement.join(DIR, jf.freeName(prepare(jf), ReadableNames.sanitize(editing.name) + ENDING));
            } else {
                out.put("from", editing.look.optString("id"));
                out.put("name", editing.name + " (mine)");
                rel = Placement.join(DIR, jf.freeName(prepare(jf), ReadableNames.sanitize(editing.name + " (mine)") + ENDING));
            }
            write(jf, rel, out);
            TextLabPreviews.get(c).remake(Collections.singletonList(rel));
            return new Done(rel, null, out);
        } catch (Exception e) {
            Log.w(TAG, "look not saved", e);
            return new Done(null, why(c, com.fadcam.R.string.textlab_not_saved, com.fadcam.R.string.textlab_not_saved_full, e));
        }
    }

    /** Give an own look a new name: its file and its moving preview follow. */
    @WorkerThread
    @NonNull
    public static Done rename(@NonNull Context c, @NonNull TextLookShelf.Item mine, @NonNull String name) {
        if (mine.from != TextLookShelf.From.MINE) return new Done(null, c.getString(com.fadcam.R.string.textlab_only_rename));
        return renamePath(c, mine.path, name);
    }

    /** A look file in the folder renamed (the Library's Rename too): its moving preview follows. */
    @WorkerThread
    @NonNull
    public static Done renamePath(@NonNull Context c, @NonNull String path, @NonNull String name) {
        String clean = ReadableNames.sanitize(name).trim();
        if (clean.isEmpty()) return new Done(null, c.getString(com.fadcam.R.string.textlab_needs_name));
        TextLookShelf.Item mine;
        try {
            JoyFolder jf0 = folder(c);
            mine = new TextLookShelf.Item("folder:" + path, FileKind.baseOf(Placement.nameOf(path)), "My looks",
                    TextLookShelf.From.MINE, new JSONObject(new String(jf0.readAll(path), StandardCharsets.UTF_8)), path);
        } catch (Exception e) {
            return new Done(null, why(c, com.fadcam.R.string.textlab_not_renamed, com.fadcam.R.string.textlab_not_renamed_full, e));
        }
        try {
            JoyFolder jf = folder(c);
            String dir = Placement.parentOf(mine.path), had = Placement.nameOf(mine.path);
            JSONObject look = new JSONObject(mine.look.toString());
            boolean same = clean.equals(look.optString("name"));
            look.put("name", clean);
            // The name it has already (or only its capitals changed) is its own, not taken: "Dust" stays "Dust".
            boolean own = had.equalsIgnoreCase(clean + ENDING);
            String file = own ? clean + ENDING : jf.freeName(dir, clean + ENDING);
            String rel = Placement.join(dir, file);
            if (own) {
                if (!same) write(jf, mine.path, look);
                if (had.equals(file)) return new Done(mine.path, null);
                // capitals only: phones' storage takes both for one file, so it goes by way of another name
                String by = jf.freeName(dir, clean + " 2" + ENDING);
                if (!jf.fs.rename(mine.path, by)) return new Done(mine.path, null);
                if (!jf.fs.rename(Placement.join(dir, by), file)) {
                    jf.fs.rename(Placement.join(dir, by), had);
                    return new Done(mine.path, null);
                }
                jf.index.remove(mine.path);
                index(jf, rel);
            } else {
                write(jf, rel, look);
            }
            String[] oldSheets = LookPreview.sheetNames(FileKind.baseOf(Placement.nameOf(mine.path)));
            String[] newSheets = LookPreview.sheetNames(FileKind.baseOf(file));
            for (int i = 0; i < oldSheets.length; i++) {   // the WebP preview, and an older PNG one
                String oldSheet = Placement.join(dir, oldSheets[i]);
                if (!oldSheets[i].equals(newSheets[i]) && jf.fs.stat(oldSheet) != null && jf.fs.rename(oldSheet, newSheets[i])) {
                    jf.index.remove(oldSheet);
                    index(jf, Placement.join(dir, newSheets[i]));
                }
            }
            if (!own) {
                jf.fs.delete(mine.path);
                jf.index.remove(mine.path);
            }
            com.fadcam.joyfolder.Versions.follow(jf, mine.path, rel);
            cc.joycreator.avatar.file.RenamedFiles.moved(c, mine.path, rel);
            list(jf);
            return new Done(rel, null);
        } catch (Exception e) {
            Log.w(TAG, "look not renamed", e);
            return new Done(null, why(c, com.fadcam.R.string.textlab_not_renamed, com.fadcam.R.string.textlab_not_renamed_full, e));
        }
    }

    /** An own look and its preview to the folder's Trash (kept 30 days). */
    @WorkerThread
    @NonNull
    public static Done delete(@NonNull Context c, @NonNull TextLookShelf.Item mine) {
        if (mine.from != TextLookShelf.From.MINE) return new Done(null, c.getString(com.fadcam.R.string.textlab_only_delete));
        try {
            JoyFolder jf = folder(c);
            long now = System.currentTimeMillis();
            jf.trash(mine.path, now);
            for (String sheet : LookPreview.sheetNames(FileKind.baseOf(Placement.nameOf(mine.path)))) {
                String rel = Placement.join(Placement.parentOf(mine.path), sheet);
                if (jf.fs.stat(rel) != null) jf.trash(rel, now);
            }
            list(jf);
            return new Done(null, null);
        } catch (Exception e) {
            Log.w(TAG, "look not deleted", e);
            return new Done(null, why(c, com.fadcam.R.string.textlab_not_deleted, com.fadcam.R.string.textlab_not_deleted_full, e));
        }
    }

    /** Back to the original: the person's copy of a built-in look goes to Trash, so the built-in shows again. */
    @WorkerThread
    @NonNull
    public static Done revert(@NonNull Context c, @NonNull TextLookShelf.Item mine) {
        if (!isCopyOfBuiltIn(mine)) return new Done(null, c.getString(com.fadcam.R.string.textlab_no_original));
        return delete(c, mine);
    }

    /** The look file and its moving preview beside it (what goes to Trash together). */
    @NonNull
    public static List<String> withSheet(@NonNull String lookPath) {
        List<String> out = new ArrayList<>();
        out.add(lookPath);
        for (String sheet : LookPreview.sheetNames(FileKind.baseOf(Placement.nameOf(lookPath)))) {
            out.add(Placement.join(Placement.parentOf(lookPath), sheet));   // WebP, or an older PNG
        }
        return out;
    }

    // ---- folder -------------------------------------------------------------------------------------

    @NonNull
    private static JoyFolder folder(@NonNull Context c) throws java.io.IOException {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) throw new java.io.IOException("the Joy Creator folder could not be reached");
        return jf;
    }

    @NonNull
    private static String prepare(@NonNull JoyFolder jf) throws java.io.IOException {
        return jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.LOOK);
    }

    private static void write(@NonNull JoyFolder jf, @NonNull String rel, @NonNull JSONObject look) throws Exception {
        // readable by hand: org.json writes every slash with a backslash before it, which no person would
        jf.writeAtomic(rel, look.toString(2).replace("\\/", "/").getBytes(StandardCharsets.UTF_8));
        index(jf, rel);
        list(jf);
    }

    /** The folder's list, after the look itself is safe: on a phone too full for the list, the look was called not saved and the next Save made a second one. */
    static void list(@NonNull JoyFolder jf) {
        try {
            jf.saveIndex();
        } catch (java.io.IOException | RuntimeException e) {
            Log.w(TAG, "the folder's list was not written", e);
        }
    }

    /** One plain sentence for a look that was not saved, renamed or deleted: a full phone is said as that. */
    @NonNull
    static String why(@NonNull Context c, int what, int full, @NonNull Exception e) {
        if (com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e)) return c.getString(full);
        return cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(c.getString(what, com.fadcam.joyfolder.SpaceErrors.plainHere(e)),
                c.getString(com.fadcam.R.string.textlab_did_not_work));
    }

    private static void index(@NonNull JoyFolder jf, @NonNull String rel) throws java.io.IOException {
        JoyFs.Entry e = jf.fs.stat(rel);
        if (e != null) jf.index.put(rel, e.size, e.modified, Fingerprint.of(jf.fs, rel), null);
    }
}
