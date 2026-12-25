package com.fadcam.ui.library;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.joyfolder.Versions;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.model.TrashItem;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.DiskStamp;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Joybot's hands in the Library (R-LI1, R-LI2): what its long-press sheet does, through the same {@link LibraryActions}, waited
 * for, with a way back for each. Every method blocks: never on the main thread. A thing that can't be done throws, in words.
 */
public final class LibraryHands {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long WAIT_S = 180;

    private LibraryHands() { }

    /** What was done, and how it is taken back. */
    public static final class Did {
        @NonNull public final String said;
        @Nullable public final AppUndo.Now now;
        @Nullable public final AppUndo.Back back;

        Did(@NonNull String said, @Nullable AppUndo.Now now, @Nullable AppUndo.Back back) {
            this.said = said;
            this.now = now;
            this.back = back;
        }
    }

    /** Why something can't be done, in words for the person. */
    public static final class Cannot extends Exception {
        Cannot(@NonNull String why) { super(why); }
    }

    private interface Start<T> { void go(@NonNull java.util.function.Consumer<T> then); }

    /** Presses it on the main thread, as a finger would, and waits for its answer. */
    private static <T> T wait(@NonNull Context app, @NonNull Start<T> start) throws Cannot {
        final CountDownLatch done = new CountDownLatch(1);
        final List<T> got = Collections.synchronizedList(new ArrayList<>());
        MAIN.post(() -> start.go(t -> { got.add(t); done.countDown(); }));
        try {
            if (done.await(WAIT_S, TimeUnit.SECONDS)) return got.get(0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        throw new Cannot("The Library is still busy with that. Look there in a moment.");
    }

    /** On the folder's own thread. */
    private static <T> T inFolder(@NonNull Callable<T> job) throws Exception {
        try {
            return JoyFolderHome.io().submit(job).get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }

    @NonNull
    private static JoyFolder folder(@NonNull Context app, int otherwise) throws Cannot {
        JoyFolder jf = JoyFolderHome.isReachable(app) ? JoyFolderHome.open(app) : null;
        if (jf == null) throw new Cannot(app.getString(otherwise));
        return jf;
    }

    // ── names ──

    @WorkerThread
    @NonNull
    public static Did rename(@NonNull Context app, @NonNull LibraryItem it, @NonNull String name) throws Exception {
        if (!LibraryActions.canRename(it)) throw new Cannot("“" + it.name + "” can't be renamed from the Library.");
        if (LibraryMoves.isPlainFile(it)) {
            Object[] r = wait(app, then -> LibraryActions.renameFile(app, it, name, (said, now) -> then.accept(new Object[]{said, now})));
            LibraryItem now = (LibraryItem) r[1];
            if (now == null) throw new Cannot((String) r[0]);
            return new Did((String) r[0], thereAt(app, now.folderPath), back(app, Collections.singletonList(new String[]{it.folderPath, now.folderPath})));
        }
        if (LibraryGlance.isTextLabLook(it)) {
            String to = renameLook(app, it.folderPath, name);
            return new Did(app.getString(R.string.library_renamed), thereAt(app, to), () -> {
                renameLook(app, to, it.name);
                return app.getString(R.string.library_rename_undone);
            });
        }
        renameWork(app, it, name);
        return new Did(app.getString(R.string.library_renamed), () -> nameOf(app, it), () -> {
            renameWork(app, it, it.name);
            return app.getString(R.string.library_rename_undone);
        });
    }

    @NonNull
    private static String renameLook(Context app, String rel, String name) throws Exception {
        cc.joycreator.textlab.TlLookFiles.Done d = inFolder(() -> cc.joycreator.textlab.TlLookFiles.renamePath(app, rel, name));
        if (!d.ok() || d.rel == null) throw new Cannot(d.problem == null ? app.getString(R.string.library_rename_failed) : d.problem);
        return d.rel;
    }

    /** A project or a drawing: it stays the same thing under another name. */
    private static void renameWork(Context app, LibraryItem it, String name) throws Cannot {
        String said = wait(app, then -> LibraryActions.rename(app, it, name, (m, changed) -> then.accept(m)));
        if (!said.equals(app.getString(R.string.library_renamed))) throw new Cannot(said);
    }

    @Nullable
    private static String nameOf(Context app, LibraryItem it) {
        if (it.projectId != null) {
            FaditorProject p = new ProjectStorage(app).load(it.projectId);
            return p == null ? null : p.getName();
        }
        for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing d : cc.joycreator.joybrush.android.library.DrawingLibrary.list(app)) {
            if (d.file.equals(it.drawingFile)) return d.name;
        }
        return null;
    }

    // ── places ──

    /** The folders a file may go to, "" being the top; as the Move sheet lists them. */
    @WorkerThread
    @NonNull
    public static List<String> folders(@NonNull Context app, @NonNull LibraryItem it) throws Exception {
        return wait(app, then -> LibraryActions.places(app, it, (here, dirs) -> then.accept(dirs)));
    }

    /** "Recordings › Voice"; the top has a name too. */
    @NonNull
    public static String readable(@NonNull Context app, @NonNull String dir) {
        return LibraryMoves.readable(dir, app.getString(R.string.library_move_top));
    }

    @WorkerThread
    @NonNull
    public static Did move(@NonNull Context app, @NonNull List<LibraryItem> its, @NonNull String dir) throws Exception {
        for (LibraryItem it : its) if (!LibraryActions.canMove(it)) {
            throw new Cannot("“" + it.name + "” can't be moved: only files (recordings, exports, pictures, sounds, documents) can. Projects, drawings and looks have their own homes.");
        }
        List<String[]> went = new ArrayList<>();
        List<String> why = new ArrayList<>();
        String said = "";
        for (LibraryItem it : its) {
            if (Placement.parentOf(it.folderPath).equals(dir)) { why.add("“" + it.name + "” is in there already."); continue; }
            Object[] r = wait(app, then -> LibraryActions.move(app, it, dir, (m, now) -> then.accept(new Object[]{m, now})));
            if (r[1] == null) { why.add("“" + it.name + "”: " + r[0]); continue; }
            said = (String) r[0];
            went.add(new String[]{it.folderPath, ((LibraryItem) r[1]).folderPath});
        }
        if (went.isEmpty()) throw new Cannot(String.join(" ", why));
        if (went.size() > 1) said = "Moved " + went.size() + " things to " + readable(app, dir) + ".";
        if (!why.isEmpty()) said += " " + String.join(" ", why);
        List<String> at = new ArrayList<>();
        for (String[] w : went) at.add(w[1]);
        return new Did(said, thereAt(app, at.toArray(new String[0])), back(app, went));
    }

    /** Files renamed or moved ({was, now}): each back to its old name and folder, the last one first. */
    @NonNull
    private static AppUndo.Back back(Context app, List<String[]> went) {
        return () -> {
            String said = "";
            int back = 0;
            for (int i = went.size() - 1; i >= 0; i--) {
                String[] w = went.get(i);
                Object[] r = wait(app, then -> LibraryActions.backTo(w[0], w[1]).run(app, (m, changed) -> then.accept(new Object[]{m, changed})));
                if ((Boolean) r[1]) back++;
                said = (String) r[0];
            }
            if (back == 0) throw new Cannot(said);
            return went.size() == 1 ? said : back + " of " + went.size() + " things are back where they were.";
        };
    }

    /** Which of these files are where he left them: another answer later means somebody moved or renamed one. */
    @NonNull
    private static AppUndo.Now thereAt(Context app, String... rels) {
        return () -> inFolder(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            StringBuilder b = new StringBuilder();
            for (String rel : rels) b.append(jf != null && jf.fs.stat(rel) != null ? '1' : '0');
            return b.toString();
        });
    }

    /** Whether this file of the folder is there. */
    @WorkerThread
    public static boolean isThere(@NonNull Context app, @NonNull String rel) throws Exception { return "1".equals(thereAt(app, rel).read()); }

    // ── Trash ──

    @WorkerThread
    @NonNull
    public static Did trash(@NonNull Context app, @NonNull List<LibraryItem> its) throws Exception {
        for (LibraryItem it : its) if (!LibraryActions.canTrash(it)) {
            throw new Cannot("“" + it.name + "” can't go to Trash from the Library" + (it.inPack ? ": it belongs to a pack." : "."));
        }
        Object[] r = wait(app, then -> LibraryActions.trashAll(app, its, (m, changed, added) -> then.accept(new Object[]{m, changed, added})));
        if (!(Boolean) r[1]) throw new Cannot((String) r[0]);
        @SuppressWarnings("unchecked") List<TrashItem> added = (List<TrashItem>) r[2];
        return new Did((String) r[0], null, added.isEmpty() ? null : () -> {
            Object[] b = wait(app, then -> LibraryActions.undoTrash(app, added, (m, changed) -> then.accept(new Object[]{m, changed})));
            if (!(Boolean) b[1]) throw new Cannot((String) b[0]);
            return (String) b[0];
        });
    }

    // ── the Story Board ──

    @WorkerThread
    @NonNull
    public static Did pin(@NonNull Context app, @NonNull List<LibraryItem> its, boolean on) throws Exception {
        for (LibraryItem it : its) if (!LibraryStoryPin.applies(it)) throw new Cannot("“" + it.name + "”: " + app.getString(R.string.library_pin_not_file));
        return inFolder(() -> {
            JoyFolder jf = folder(app, R.string.library_pin_no_folder);
            StoryBoard b = LibraryStoryPin.target(app, StoryBoards.load(jf));
            boolean fresh = b == null;
            if (fresh && !on) throw new Cannot("There's no Story Board yet, so nothing is pinned.");
            if (fresh) b = StoryBoards.create(jf, app.getString(R.string.library_board_default_name), System.currentTimeMillis());
            List<String> pins = new ArrayList<>();
            List<StoryBoard.Card> off = new ArrayList<>();
            List<Integer> places = new ArrayList<>();
            for (LibraryItem it : its) {
                StoryBoard.Card had = b.cardFor(it.folderPath);
                if (on == (had != null)) continue;
                if (on) {
                    if (StoryBoards.pin(jf, b, it.folderPath) == null) {
                        if (pins.isEmpty()) throw new Cannot(b.isFull() ? app.getString(R.string.storyboard_full, StoryBoard.MAX_CARDS) : app.getString(R.string.library_pin_not_file));
                        break;
                    }
                    pins.add(it.folderPath);
                } else {
                    places.add(b.placeOf(had.id));
                    off.add(had);
                    b.unpin(it.folderPath);
                }
            }
            int n = pins.size() + off.size();
            if (n == 0) throw new Cannot(on ? "Already on “" + b.name + "”." : "Not on “" + b.name + "”.");
            StoryBoards.save(jf, b);
            LibraryStoryPin.reload(jf);
            String id = b.id, name = b.name;
            String said = (on ? "Pinned " : "Unpinned ") + (n == 1 ? "it" : n + " things") + (on ? " to “" : " from “") + name + "”."
                    + (n < its.size() ? " The others " + (on ? "were on it already or didn't fit." : "weren't on it.") : "");
            return new Did(said, null, () -> inFolder(() -> {
                JoyFolder f = folder(app, R.string.library_pin_no_folder);
                StoryBoard now = StoryBoards.find(StoryBoards.load(f), id);
                if (now == null) throw new Cannot("The board “" + name + "” is gone.");
                int kept = 0;
                for (String rel : pins) {
                    StoryBoard.Card c = now.cardFor(rel);
                    if (c != null && (c.note != null && !c.note.isEmpty() || !c.tags.isEmpty())) kept++;   // the person has written on it since
                    else now.unpin(rel);
                }
                for (int i = off.size() - 1; i >= 0; i--) {
                    StoryBoard.Card was = off.get(i), c = now.pin(was.rel, was.fingerprint);
                    if (c == null) { kept++; continue; }
                    now.setNote(c.id, was.note);
                    for (String t : was.tags) now.tag(c.id, t);
                    now.move(c.id, places.get(i));
                }
                if (fresh && now.cards().isEmpty()) StoryBoards.delete(f, now, System.currentTimeMillis());
                else StoryBoards.save(f, now);
                LibraryStoryPin.reload(f);
                if (kept == n) throw new Cannot(on ? "You have written on it since, so I left it on the board." : "The board is full, so I couldn't put it back.");
                return "“" + name + "” is as it was" + (kept > 0 ? ", but for " + kept + (on ? " you wrote on since." : " that didn't fit.") : ".");
            }));
        });
    }

    // ── tags, order, the gallery ──

    /** A project's tags; {@code add} and {@code remove} may both be given. */
    @WorkerThread
    @NonNull
    public static Did tag(@NonNull Context app, @NonNull LibraryItem it, @NonNull List<String> add, @NonNull List<String> remove) throws Exception {
        if (!LibraryActions.canTag(it)) throw new Cannot("Only projects have tags, and “" + it.name + "” isn't one.");
        List<String> added = new ArrayList<>(), gone = new ArrayList<>();
        tags(app, it, add, remove, added, gone);
        if (added.isEmpty() && gone.isEmpty()) throw new Cannot("“" + it.name + "” has those tags just so already.");
        return new Did("“" + it.name + "”: " + (added.isEmpty() ? "" : "tagged " + String.join(", ", added)) + (added.isEmpty() || gone.isEmpty() ? "" : "; ")
                + (gone.isEmpty() ? "" : "no longer " + String.join(", ", gone)) + ".", null, () -> {
            List<String> a = new ArrayList<>(), g = new ArrayList<>();
            tags(app, it, gone, added, a, g);
            if (a.isEmpty() && g.isEmpty()) throw new Cannot("Those tags have changed since, so I left them.");
            return "The tags of “" + it.name + "” are as they were.";
        });
    }

    private static void tags(Context app, LibraryItem it, List<String> add, List<String> remove, List<String> added, List<String> gone) throws Cannot {
        String name = ProjectTags.nameFor(it);
        String why = wait(app, then -> LibraryTags.change(app, t -> {
            for (String s : add) if (t.add(it.projectId, name, s)) added.add(ProjectTags.clean(s));
            for (String s : remove) if (t.remove(it.projectId, name, s)) gone.add(ProjectTags.clean(s));
            return !added.isEmpty() || !gone.isEmpty();
        }, (tags, problem) -> then.accept(problem == null ? "" : problem)));
        if (!why.isEmpty()) throw new Cannot(why);
    }

    @WorkerThread
    @NonNull
    public static Did sort(@NonNull Context app, @NonNull LibraryFilter.Sort by) throws Exception {
        LibraryFilter.Sort was = LibraryPrefs.sort(app);
        if (was == by) throw new Cannot("The Library is in that order already.");
        LibraryPrefs.setSort(app, by);
        return new Did("The Library shows " + words(by) + ".", () -> LibraryPrefs.sort(app).name(), () -> {
            LibraryPrefs.setSort(app, was);
            return "The Library shows " + words(was) + " again.";
        });
    }

    private static String words(LibraryFilter.Sort s) {
        return s == LibraryFilter.Sort.NAME ? "names from A to Z" : s == LibraryFilter.Sort.SIZE ? "the biggest first" : s == LibraryFilter.Sort.OLDEST ? "the oldest first" : "the newest first";
    }

    /** Copies of recordings and videos into the phone's gallery. The originals stay; the copies are the gallery's to delete. */
    @WorkerThread
    @NonNull
    public static String toGallery(@NonNull Context app, @NonNull List<LibraryItem> its) throws Exception {
        boolean any = false;
        for (LibraryItem it : its) any |= LibraryActions.canSaveToGallery(it);
        if (!any) throw new Cannot("Only recordings and videos can be saved to the gallery.");
        return wait(app, then -> LibraryActions.saveAllToGallery(app, its, (m, changed) -> then.accept(m)));
    }

    // ── earlier copies ──

    /** One kept copy of a thing, newest first in {@link #copies}. */
    public static final class Copy {
        public final long at;
        @Nullable private final File file;
        @Nullable private final Versions.Version version;

        Copy(long at, @Nullable File file, @Nullable Versions.Version version) { this.at = at; this.file = file; this.version = version; }

        @NonNull
        public String when() { return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(at)); }
    }

    @WorkerThread
    @NonNull
    public static List<Copy> copies(@NonNull Context app, @NonNull LibraryItem it) throws Exception {
        List<Copy> l = new ArrayList<>();
        if (it.kind == LibraryKind.PROJECTS && it.projectId != null) {
            for (File f : KeptCopiesSheet.copies(app, it.projectId)) l.add(new Copy(DiskStamp.keptAt(f), f, null));
        }
        if (EarlierVersionsSheet.applies(it)) {
            for (Versions.Version v : inFolder(() -> Versions.list(folder(app, R.string.versions_no_folder).fs, it.folderPath))) l.add(new Copy(v.at, null, v));
        }
        l.sort((a, b) -> Long.compare(b.at, a.at));
        return l;
    }

    /** A project becomes that copy again; anything else gets the copy as a new thing beside it. */
    @WorkerThread
    @NonNull
    public static Did bringBack(@NonNull Context app, @NonNull LibraryItem it, @NonNull Copy c) throws Exception {
        if (c.file != null) {
            File dir = new ProjectStorage(app).projectDir(it.projectId);
            if (!DiskStamp.restore(dir, c.file)) throw new Cannot(app.getString(R.string.kept_copies_failed));
            List<File> kept = DiskStamp.kept(dir, DiskStamp.BEFORE_RESTORE_PREFIX);
            File was = null;
            for (File f : kept) if (was == null || DiskStamp.keptAt(f) > DiskStamp.keptAt(was)) was = f;
            final File before = was;
            File project = new File(dir, "project.json");
            return new Did(app.getString(R.string.kept_copies_done), () -> project.length() + "@" + project.lastModified(), before == null ? null : () -> {
                if (!DiskStamp.restore(dir, before)) throw new Cannot(app.getString(R.string.kept_copies_failed));
                return "“" + it.name + "” is as it was.";
            });
        }
        String made = inFolder(() -> Versions.restoreAsCopy(folder(app, R.string.versions_no_folder), c.version, it.folderPath));
        return new Did(app.getString(R.string.versions_done, Placement.nameOf(made)), thereAt(app, made), () -> {
            if (inFolder(() -> StudioMirror.trashFiles(app, Collections.singletonList(made))) == 0) throw new Cannot("I couldn't take the copy away.");
            return "The earlier copy is in the Trash.";
        });
    }
}
