package com.fadcam.ui.library;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gathers everything the Library shows, never on the main thread, in two passes:
 *
 * <ol>
 *   <li><b>Inside the app</b> (fast): projects, drawings, sprite sheets, characters, fonts. Painted at
 *       once, so the screen is never an empty wait.</li>
 *   <li><b>The Joy Creator folder and the recordings index</b> (slower: the folder is walked on the
 *       folder's own thread, and a cold recordings index scans the disk). Merged in when it lands.</li>
 * </ol>
 *
 * A newer {@link #load} makes an older one's late results be dropped rather than painted.
 */
final class LibrarySource {

    /** Where the folder stood on the last full read, for the notice under the title. */
    enum FolderState { UNKNOWN, READ, NOT_CHOSEN, UNREACHABLE }

    interface Listener {
        /** On the main thread. {@code complete} is false for the first, app-only pass. */
        void onItems(@NonNull List<LibraryItem> items, boolean complete, @NonNull FolderState folder);
    }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "library-read");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** Loads asked for (by any screen) that have not started yet: the slow length pass gives way to them. */
    private static final java.util.concurrent.atomic.AtomicInteger WAITING = new java.util.concurrent.atomic.AtomicInteger();
    /** Most one slow length pass may hold the shared reading thread; the rest are measured on a later visit. */
    private static final long LENGTH_PASS_MS = 10_000L;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile int generation;
    /** The project tags of the last folder read or the last change (W1-P082). */
    private volatile ProjectTags lastTags = ProjectTags.parse(null);

    /** Tags just written: the next load's first pass already shows them. */
    void tagsChanged(@NonNull ProjectTags tags) {
        lastTags = tags;
    }

    LibrarySource(@NonNull Context context) {
        this.app = context.getApplicationContext();
    }

    /** Stop delivering: the screen is going away. */
    void cancel() {
        generation++;
    }

    void load(@NonNull Listener listener) {
        final int gen = ++generation;
        WAITING.incrementAndGet();
        WORK.execute(() -> {
            WAITING.decrementAndGet();
            // R3-LIB-03: a load that was already replaced or cancelled while it waited for this thread does none
            // of its reading (the project files, the parts, the folder walk).
            if (gen != generation) return;
            final ProjectStorage storage = new ProjectStorage(app);
            final List<ProjectStorage.ProjectSummary> projects = listProjects(storage);
            if (gen != generation) return;
            final List<LibraryItem> rest = readRestOfApp(storage, projects);
            final Set<String> projectIds = new HashSet<>();
            for (ProjectStorage.ProjectSummary p : projects) projectIds.add(p.id);
            // The tags last read stay on the cards until the folder is read again: no flicker after a change.
            // LIB-x2: the folder's files of the last read and any export just finished stay on this quick pass;
            // it used to carry the app's own items only, so every folder file left the screen and came back.
            List<LibraryItem> first = LibraryShelf.get().firstPass(withProjects(projects, rest), System.currentTimeMillis());
            lastTags.applyTo(first);
            post(gen, listener, first, false, FolderState.UNKNOWN);

            JoyFolderHome.io().execute(() -> {
                if (gen != generation) return;   // R3-LIB-03: do not walk the folder for a superseded load
                FolderReader.Result folder;
                try {
                    folder = FolderReader.read(app, projectIds);
                } catch (Throwable t) {
                    FLog.w("LibrarySource", "folder read failed", t);
                    folder = new FolderReader.Result(FolderReader.State.UNREACHABLE, new ArrayList<>());
                }
                final FolderReader.Result f = folder;
                WORK.execute(() -> {
                    if (gen != generation) return;
                    // The project cards are made again: their layers and running time were read
                    // meanwhile (below), on this same single thread, so this merge sees them.
                    List<LibraryItem> outside = new ArrayList<>(f.items);
                    outside.addAll(CaptureReader.read(app, f.state == FolderReader.State.READ));
                    // LIB-x2: an export the walk did not see yet (it was finished a moment ago) stays on.
                    List<LibraryItem> all = LibraryShelf.get().fullPass(withProjects(projects, rest), outside,
                            System.currentTimeMillis());
                    if (f.state == FolderReader.State.READ) lastTags = f.tags;
                    lastTags.applyTo(all);
                    ProjectFacts.speakFor(all);
                    post(gen, listener, VideoLengths.apply(app, all), true, stateOf(f.state));
                    // REB-REC 12-10: recordings with no saved running time are measured after the paint,
                    // and the cards that learned one are painted again (the rest compare equal, untouched).
                    final long until = System.currentTimeMillis() + LENGTH_PASS_MS;
                    if (VideoLengths.read(app, all, () -> gen == generation && WAITING.get() == 0
                            && System.currentTimeMillis() < until)) {
                        post(gen, listener, VideoLengths.apply(app, all), true, stateOf(f.state));
                    }
                });
                if (f.state == FolderReader.State.READ) {   // LIB-MESS: so Move to Trash still works once the phone is full
                    com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
                    if (jf != null) jf.keepRoom();
                }
            });
            // While the folder is walked on its own thread: each project's layers and running time
            // (slow on first sight, remembered after; see ProjectFacts).
            if (gen == generation) ProjectFacts.read(app, storage, projects);
        });
    }

    @NonNull
    private static List<ProjectStorage.ProjectSummary> listProjects(@NonNull ProjectStorage storage) {
        try {
            return storage.listProjects();
        } catch (Throwable t) {
            FLog.w("LibrarySource", "projects unreadable", t);
            return new ArrayList<>();
        }
    }

    /** Everything inside the app except the projects themselves: their sheets and characters, drawings, fonts. */
    @NonNull
    private List<LibraryItem> readRestOfApp(@NonNull ProjectStorage storage,
                                            @NonNull List<ProjectStorage.ProjectSummary> projects) {
        List<LibraryItem> out = new ArrayList<>();
        try {
            out.addAll(PartsReader.read(app, storage, projects));
        } catch (Throwable t) {
            FLog.w("LibrarySource", "sheets and characters unreadable", t);
        }
        out.addAll(WorkReader.drawings(app));
        out.addAll(SupplyReader.fonts(app));
        return out;
    }

    /** A fresh list: the project cards (with whatever facts are known now), then the rest. */
    @NonNull
    private List<LibraryItem> withProjects(@NonNull List<ProjectStorage.ProjectSummary> projects,
                                           @NonNull List<LibraryItem> rest) {
        List<LibraryItem> out = new ArrayList<>(WorkReader.projects(app, projects));
        out.addAll(rest);
        return out;
    }

    private void post(int gen, @NonNull Listener l, @NonNull List<LibraryItem> items, boolean complete,
                      @NonNull FolderState state) {
        final List<LibraryItem> frozen = Collections.unmodifiableList(items);
        main.post(() -> {
            if (gen == generation) l.onItems(frozen, complete, state);
        });
    }

    @NonNull
    private static FolderState stateOf(@NonNull FolderReader.State s) {
        switch (s) {
            case READ:       return FolderState.READ;
            case NOT_CHOSEN: return FolderState.NOT_CHOSEN;
            default:         return FolderState.UNREACHABLE;
        }
    }
}
