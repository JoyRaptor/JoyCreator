package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoardSend;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * FLD-d: the Story Board screen's reading and writing, always off the main thread (JoyFolderHome.io()). Boards come
 * from {@link StoryBoards}; each FILE card becomes a {@link LibraryItem} made the way the Library makes its folder
 * cards, so a card shows the same picture, name and kind as in the Library and opens the same way. Only the board's
 * own files are looked at (never a whole-folder scan: a real folder takes ~20 s).
 */
final class StoryBoardData {

    private static final String TAG = "StoryBoardData";

    /**
     * What the screen shows: every board, and the Library item behind each FILE card, by board id and then card id
     * (every board counts its cards from c1, so a card id alone is another board's card too).
     */
    static final class Loaded {
        @Nullable final String error;
        final List<StoryBoard> boards;
        final Map<String, Map<String, LibraryItem>> items;
        /** Detect's moment behind each SNAPSHOT card, by snapshot id (what Send to Studio needs). */
        final Map<String, StoryBoardSend.Moment> moments;
        /** Detect's board, when the screen was opened from Detect (made if there was none). */
        @Nullable final StoryBoard detect;

        Loaded(@Nullable String error, List<StoryBoard> boards, Map<String, Map<String, LibraryItem>> items) {
            this(error, boards, items, new HashMap<>(), null);
        }

        Loaded(@Nullable String error, List<StoryBoard> boards, Map<String, Map<String, LibraryItem>> items,
               Map<String, StoryBoardSend.Moment> moments, @Nullable StoryBoard detect) {
            this.error = error;
            this.boards = boards;
            this.items = items;
            this.moments = moments;
            this.detect = detect;
        }
    }

    private StoryBoardData() {}

    /**
     * Reads every board (each relinked by fingerprint first), the items for every FILE card on them, and Detect's
     * snapshot behind every SNAPSHOT card. With {@code detect}, Detect's own board is found or made.
     */
    @NonNull
    static Loaded load(@NonNull Context c, boolean detect) {
        JoyFolder jf = JoyFolderHome.open(c);
        SafJoyFs saf = jf == null ? null : JoyFolderHome.fsOf(jf);
        if (jf == null || saf == null) return new Loaded("folder", new ArrayList<>(), new HashMap<>());
        try {
            List<StoryBoard> boards = StoryBoards.read(jf);
            StoryBoard d = detect ? StoryBoards.detectBoard(jf, boards,
                    c.getString(com.fadcam.R.string.storyboard_detect_board), System.currentTimeMillis()) : null;
            // a film card says how long it runs, as in the Library: the lengths already known (none is measured here)
            Map<String, Map<String, LibraryItem>> items = withLengths(c, itemsFor(jf, saf, boards));
            Map<String, StoryBoardSend.Moment> moments = new HashMap<>();
            snapshotsFor(c, boards, items, moments);
            return new Loaded(null, boards, items, moments, d);
        } catch (Exception e) {
            FLog.w(TAG, "boards not read", e);
            return new Loaded("read", new ArrayList<>(), new HashMap<>());
        }
    }

    @NonNull
    static Map<String, Map<String, LibraryItem>> itemsFor(@NonNull JoyFolder jf, @NonNull SafJoyFs saf,
                                                          @NonNull List<StoryBoard> boards) {
        Map<String, Map<String, LibraryItem>> out = new HashMap<>();
        for (StoryBoard b : boards) {
            Map<String, LibraryItem> mine = new HashMap<>();
            out.put(b.id, mine);
            for (StoryBoard.Card card : b.cards()) {
                if (card.kind != StoryBoard.Kind.FILE || card.rel == null || card.missing) continue;
                LibraryItem it = itemOf(jf, saf, card.rel);
                if (it != null) mine.put(card.id, it);
            }
        }
        return out;
    }

    /** The same cards with every running time the Library already knows (copies; nothing given is changed). Cheap. */
    @NonNull
    static Map<String, Map<String, LibraryItem>> withLengths(@NonNull Context c, @NonNull Map<String, Map<String, LibraryItem>> items) {
        Map<String, Map<String, LibraryItem>> out = new HashMap<>();
        for (Map.Entry<String, Map<String, LibraryItem>> b : items.entrySet()) {
            List<String> ids = new ArrayList<>(b.getValue().keySet());
            List<LibraryItem> its = new ArrayList<>(ids.size());
            for (String id : ids) its.add(b.getValue().get(id));
            List<LibraryItem> got = VideoLengths.apply(c, its);
            Map<String, LibraryItem> mine = new HashMap<>();
            for (int i = 0; i < ids.size(); i++) mine.put(ids.get(i), got.get(i));
            out.put(b.getKey(), mine);
        }
        return out;
    }

    /**
     * Measures the films whose length nobody knows yet, as the Library's slow pass does (and saves each answer where the
     * Library reads it). Slow: off the main thread and off the folder's own queue. True when one was learned.
     */
    static boolean measure(@NonNull Context c, @NonNull List<LibraryItem> films,
                           @NonNull java.util.function.BooleanSupplier wanted) {
        return VideoLengths.read(c, films, wanted);
    }

    /**
     * Each SNAPSHOT card's picture (as a Library photo item, so it shows and opens like one) and its moment.
     * A snapshot Detect no longer has gets neither (shown as gone, left out of Send).
     */
    private static void snapshotsFor(@NonNull Context c, @NonNull List<StoryBoard> boards,
                                     @NonNull Map<String, Map<String, LibraryItem>> items,
                                     @NonNull Map<String, StoryBoardSend.Moment> moments) {
        List<String> uids = new ArrayList<>();
        for (StoryBoard b : boards) {
            for (StoryBoard.Card card : b.cards()) {
                if (card.kind == StoryBoard.Kind.SNAPSHOT && card.snapshot != null && !uids.contains(card.snapshot)) {
                    uids.add(card.snapshot);
                }
            }
        }
        if (uids.isEmpty()) return;
        Map<String, com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia> rows = new HashMap<>();
        try {
            for (int at = 0; at < uids.size(); at += 400) {   // SQLite's limit on one IN list
                for (com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia r
                        : com.fadcam.forensics.data.local.ForensicsDatabase.getInstance(c).aiEventSnapshotDao()
                        .getSnapshotsByUid(uids.subList(at, Math.min(uids.size(), at + 400)))) {
                    if (r != null && r.snapshotUid != null) rows.put(r.snapshotUid, r);
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Detect's snapshots not read", e);
            return;
        }
        Map<String, Boolean> gone = new HashMap<>();         // the film itself is looked for, not what Detect last noted
        for (StoryBoard b : boards) {
            for (StoryBoard.Card card : b.cards()) {
                if (card.kind != StoryBoard.Kind.SNAPSHOT || card.snapshot == null) continue;
                com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia r = rows.get(card.snapshot);
                if (r == null) continue;
                String label = StoryBoardSend.label(r.className != null ? r.className : r.eventType);
                String name = (label == null ? c.getString(com.fadcam.R.string.storyboard_kind_snapshot) : label)
                        + " " + clock(r.timelineMs);
                LibraryItem it = new LibraryItem("snapshot:" + r.snapshotUid, LibraryKind.PHOTOS, name,
                        r.capturedEpochMs, -1L, false);
                it.fileKind = FileKind.IMAGE;
                it.uri = r.imageUri;
                it.thumb = r.imageUri;
                items.computeIfAbsent(b.id, k -> new HashMap<>()).put(card.id, it);
                if (!gone.computeIfAbsent(r.mediaUri == null ? "" : r.mediaUri, u -> com.fadcam.forensics.service.FilmFiles.gone(c, u))) {
                    moments.put(card.snapshot, new StoryBoardSend.Moment(r.mediaUri, r.timelineMs, label));
                }
            }
        }
    }

    /** These moments, without those whose film has gone. */
    @NonNull
    static Map<String, StoryBoardSend.Moment> stillThere(@NonNull Context c, @NonNull Map<String, StoryBoardSend.Moment> moments) {
        Map<String, Boolean> gone = new HashMap<>();
        Map<String, StoryBoardSend.Moment> there = new HashMap<>(moments);
        there.values().removeIf(m -> gone.computeIfAbsent(m.recording, u -> com.fadcam.forensics.service.FilmFiles.gone(c, u)));
        return there;
    }

    /** {@code copy} with its files looked for now (nothing is saved): one can have gone since the board was read. */
    @NonNull
    static StoryBoard lookAgain(@NonNull Context c, @NonNull StoryBoard copy) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return copy;
        try {
            StoryBoards.look(jf, copy);
        } catch (Exception e) {
            FLog.w(TAG, "files not looked for: " + copy.id, e);
        }
        return copy;
    }

    /** m:ss into the recording. */
    @NonNull
    static String clock(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        return (s / 60L) + ":" + (s % 60L < 10L ? "0" : "") + (s % 60L);
    }

    /**
     * Detect's door: pins Detect's snapshots to Detect's own board (made the first time), each tagged with Detect's
     * label ("person", "pet"; owner's pick E2). Returns how many were added (already pinned ones are not counted),
     * or -1 when there is no Joy Creator folder or the board could not be written.
     */
    static int pinSnapshots(@NonNull Context c,
                            @NonNull List<com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia> rows) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return -1;
        try {
            List<StoryBoard> boards = StoryBoards.load(jf);
            StoryBoard d = StoryBoards.detectBoard(jf, boards, c.getString(com.fadcam.R.string.storyboard_detect_board),
                    System.currentTimeMillis());
            int added = 0;
            for (com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia r : rows) {
                if (r == null || r.snapshotUid == null) continue;
                int before = d.cards().size();
                StoryBoard.Card card = d.pinSnapshot(r.snapshotUid);
                if (card == null) continue;
                if (d.cards().size() > before) {
                    added++;
                    String label = StoryBoardSend.label(r.className != null ? r.className : r.eventType);
                    if (label != null) d.tag(card.id, label.toLowerCase(java.util.Locale.ROOT));
                }
            }
            StoryBoards.save(jf, d);
            return added;
        } catch (Exception e) {
            FLog.w(TAG, "snapshots not pinned", e);
            return -1;
        }
    }

    /** A folder file as the Library shows it (FolderReader's card, without the project and pack special cases). */
    @Nullable
    static LibraryItem itemOf(@NonNull JoyFolder jf, @NonNull SafJoyFs saf, @NonNull String rel) {
        try {
            String file = Placement.nameOf(rel);
            FileKind fk = FileKind.of(file);
            FolderIndex.Item fi = jf.index.get(rel);
            long modified = fi != null ? fi.modified : 0L, size = fi != null ? fi.size : -1L;
            String origin = fi != null ? fi.origin : null;
            LibraryKind kind = LibraryClassifier.kindOf(file, origin, FolderReader.captureOf(file));
            LibraryItem it = new LibraryItem("folder:" + rel, kind, FileKind.baseOf(file), modified, size,
                    LibraryClassifier.isSharedIn(origin));
            it.fileKind = fk;
            it.fileName = file;
            it.folderPath = rel;
            Uri doc = saf.documentUri(rel);
            it.uri = doc == null ? null : doc.toString();
            if (fk == FileKind.VIDEO || fk == FileKind.IMAGE) it.thumb = it.uri;
            return it;
        } catch (Exception e) {
            FLog.w(TAG, "card file not read: " + rel, e);
            return null;
        }
    }

    /** Writes one board; false (and logged) when it could not be written. */
    static boolean save(@NonNull Context c, @NonNull StoryBoard b) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return false;
        try {
            StoryBoards.save(jf, b);
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "board not saved: " + b.id, e);
            return false;
        }
    }

    @Nullable
    static StoryBoard create(@NonNull Context c, @NonNull String name) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return null;
        try {
            return StoryBoards.create(jf, name, System.currentTimeMillis());
        } catch (Exception e) {
            FLog.w(TAG, "board not made", e);
            return null;
        }
    }

    /** Moves the board's file to Recently Deleted; false when it could not. */
    static boolean delete(@NonNull Context c, @NonNull StoryBoard b) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return false;
        try {
            StoryBoards.delete(jf, b, System.currentTimeMillis());
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "board not deleted: " + b.id, e);
            return false;
        }
    }
}
