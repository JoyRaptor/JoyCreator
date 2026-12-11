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

    /** What the screen shows: every board, and the Library item behind each FILE card (by card id). */
    static final class Loaded {
        @Nullable final String error;
        final List<StoryBoard> boards;
        final Map<String, LibraryItem> items;

        Loaded(@Nullable String error, List<StoryBoard> boards, Map<String, LibraryItem> items) {
            this.error = error;
            this.boards = boards;
            this.items = items;
        }
    }

    private StoryBoardData() {}

    /** Reads every board (each relinked by fingerprint first) and the items for every FILE card on them. */
    @NonNull
    static Loaded load(@NonNull Context c) {
        JoyFolder jf = JoyFolderHome.open(c);
        SafJoyFs saf = jf == null ? null : JoyFolderHome.fsOf(jf);
        if (jf == null || saf == null) return new Loaded("folder", new ArrayList<>(), new HashMap<>());
        try {
            List<StoryBoard> boards = StoryBoards.load(jf);
            for (StoryBoard b : boards) StoryBoards.relink(jf, b);
            return new Loaded(null, boards, itemsFor(jf, saf, boards));
        } catch (Exception e) {
            FLog.w(TAG, "boards not read", e);
            return new Loaded("read", new ArrayList<>(), new HashMap<>());
        }
    }

    @NonNull
    static Map<String, LibraryItem> itemsFor(@NonNull JoyFolder jf, @NonNull SafJoyFs saf, @NonNull List<StoryBoard> boards) {
        Map<String, LibraryItem> out = new HashMap<>();
        for (StoryBoard b : boards) {
            for (StoryBoard.Card card : b.cards()) {
                if (card.kind != StoryBoard.Kind.FILE || card.rel == null || card.missing) continue;
                LibraryItem it = itemOf(jf, saf, card.rel);
                if (it != null) out.put(card.id, it);
            }
        }
        return out;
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
