package com.fadcam.joyfolder.android;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;

import java.util.List;

/**
 * FLD-d: pin a file to a Story Board from anywhere that only has a link to it (the video player, Joybot's
 * {@code player_pin_storyboard}). Accepts a Joy-folder path, a {@code content://} URI into the folder, a
 * {@code file://} URI or an absolute path. Files outside the Joy Creator folder can't be pinned (a card never
 * holds a copy). Blocking: call on {@link JoyFolderHome#io()}, never the main thread.
 */
public final class StoryBoardPins {

    private static final String TAG = "StoryBoardPins";

    private StoryBoardPins() {}

    /** What a pin did. {@code ok} false: nothing changed, {@code why} says why in plain words. */
    public static final class Result {
        public final boolean ok;
        /** Already on the board: nothing changed, {@link #undo} does nothing. */
        public final boolean already;
        @Nullable public final String boardId, boardName, rel, cardId;
        /** 1-based place in the story, 0 when not pinned. */
        public final int place;
        @Nullable public final String why;
        /** Takes the pin back (one step). Blocking, like {@link #pin}: run it on {@link JoyFolderHome#io()}. */
        @NonNull public final Runnable undo;

        Result(boolean ok, boolean already, String boardId, String boardName, String rel, String cardId, int place,
               String why, Runnable undo) {
            this.ok = ok;
            this.already = already;
            this.boardId = boardId;
            this.boardName = boardName;
            this.rel = rel;
            this.cardId = cardId;
            this.place = place;
            this.why = why;
            this.undo = undo;
        }

        static Result no(String why) {
            return new Result(false, false, null, null, null, null, 0, why, () -> { });
        }
    }

    /** The Joy-folder path of {@code link}, or null when it is not a file inside the folder. Blocking. */
    @Nullable
    public static String relOf(@NonNull Context c, @Nullable String link) {
        if (link == null || link.isEmpty()) return null;
        if (link.startsWith("content://")) {
            JoyFolder jf = JoyFolderHome.open(c);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            String rel = saf == null ? null : saf.relOf(Uri.parse(link));
            return rel == null || rel.isEmpty() ? null : rel;
        }
        Uri tree = JoyFolderHome.treeUri(c);
        String treeId = null;
        if (tree != null) {
            try {
                treeId = DocumentsContract.getTreeDocumentId(tree);
            } catch (IllegalArgumentException ignored) { }
        }
        return StoryBoards.relFromLink(link, treeId);
    }

    /**
     * Pin the file at {@code link} to the board {@code boardId}, or to the newest board when null (a board called
     * {@code newBoardName} is made when there is none). Blocking.
     */
    @NonNull
    public static Result pin(@NonNull Context c, @NonNull String link, @Nullable String boardId,
                             @NonNull String newBoardName) {
        Context app = c.getApplicationContext();
        try {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return Result.no("Choose your Joy Creator folder first.");
            String rel = relOf(app, link);
            if (rel == null) return Result.no("Only files in your Joy Creator folder can go on a Story Board.");
            List<StoryBoard> boards = StoryBoards.load(jf);
            StoryBoard b;
            if (boardId != null) {
                b = StoryBoards.find(boards, boardId);
                if (b == null) return Result.no("That Story Board is gone.");
            } else {
                b = boards.isEmpty() ? null : boards.get(boards.size() - 1);
            }
            if (b != null && b.isPinned(rel)) {
                StoryBoard.Card had = b.cardFor(rel);
                return new Result(true, true, b.id, b.name, rel, had.id, b.placeOf(had.id), null, () -> { });
            }
            final boolean made = b == null;
            if (made) b = StoryBoards.create(jf, newBoardName, System.currentTimeMillis());
            StoryBoard.Card card = StoryBoards.pin(jf, b, rel);
            if (card == null) {
                if (made) StoryBoards.delete(jf, b, System.currentTimeMillis());
                if (b.isFull()) return Result.no("That Story Board is full: " + StoryBoard.MAX_CARDS + " cards is the most.");
                return Result.no("Only a file can go on a Story Board.");
            }
            final String id = b.id, cardId = card.id;
            Runnable undo = () -> undo(app, id, cardId, made);
            return new Result(true, false, b.id, b.name, rel, card.id, b.placeOf(card.id), null, undo);
        } catch (Exception e) {
            Log.w(TAG, "pin failed: " + link, e);
            return Result.no("Could not pin this one.");
        }
    }

    /** Take one card off again, reading the board fresh so later changes stay. A board made just for it goes too. */
    private static void undo(Context app, String boardId, String cardId, boolean made) {
        try {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return;
            StoryBoard b = StoryBoards.find(StoryBoards.load(jf), boardId);
            if (b == null || !b.remove(cardId)) return;
            if (made && b.cards().isEmpty()) jf.fs.delete(StoryBoards.relOf(b));   // empty and ours: no Trash entry
            else StoryBoards.save(jf, b);
        } catch (Exception e) {
            Log.w(TAG, "undo failed", e);
        }
    }
}
