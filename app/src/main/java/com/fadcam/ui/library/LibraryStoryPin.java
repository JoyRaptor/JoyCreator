package com.fadcam.ui.library;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.SheetKit;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * FLD-d: "Pin to Story Board" on a Library item's sheet, and the set of pinned files for the small
 * pin on Library cards. Pins go to the newest board (one named "Story Board" is made the first time);
 * choosing among several boards waits for the owner's picks on the Story Board page.
 * The file itself is never copied or changed.
 */
final class LibraryStoryPin {

    private static final String TAG = "LibraryStoryPin";

    /** Pinned files, as last loaded (read on the main thread by the card renderer). */
    private static volatile Set<String> pinned = Collections.emptySet();

    private LibraryStoryPin() {}

    /** Files of a kind a story can use: videos, pictures, sounds, documents and the person's own work. */
    static boolean applies(@NonNull LibraryItem it) {
        return it.folderPath != null && !it.folderPath.isEmpty() && !it.inPack
                && it.fileKind != null && it.fileKind.group != FileKind.Group.SUPPLY;
    }

    static boolean isPinned(@NonNull LibraryItem it) {
        return it.folderPath != null && pinned.contains(it.folderPath);
    }

    /**
     * Re-read every board's pinned files, after the Library's own scan (off the main thread). Each board first
     * finds its files again by fingerprint, so a rename or move (here, in Studio, or in a file manager) keeps
     * the pin, a file sent to Trash shows as missing on the board, and one brought back is found again.
     */
    static void reload(@NonNull JoyFolder jf) {
        try {
            pinned = StoryBoards.pinnedRels(StoryBoards.read(jf));
        } catch (Exception e) {
            FLog.w(TAG, "boards not read", e);
        }
    }

    /** Where a pin goes: the board last shown on the Story Board screen (J2), else the newest; null when none yet. */
    @androidx.annotation.Nullable
    static StoryBoard target(@NonNull Context c, @NonNull List<StoryBoard> boards) {
        StoryBoard last = StoryBoards.find(boards, StoryBoardLook.lastBoard(c));
        return last != null ? last : boards.isEmpty() ? null : boards.get(boards.size() - 1);
    }

    /** The sheet row. Its words say "Unpin" once the boards are read and this file is on the newest one. */
    static void addRow(@NonNull Context c, @NonNull com.google.android.material.bottomsheet.BottomSheetDialog d,
                       @NonNull LinearLayout actions, @NonNull LibraryItem it, @NonNull LibraryItemSheet.Listener l) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final String rel = it.folderPath;
        SheetKit.Row row = SheetKit.row(c, "push_pin", c.getString(R.string.library_action_pin_board), isPinned(it),
                SheetKit.Trail.NONE, null);
        row.view.setOnClickListener(v -> {
            d.dismiss();
            JoyFolderHome.io().execute(() -> {
                String msg;
                boolean changed = false;
                try {
                    JoyFolder jf = JoyFolderHome.open(app);
                    if (jf == null) {
                        msg = app.getString(R.string.library_pin_no_folder);
                    } else {
                        List<StoryBoard> boards = StoryBoards.load(jf);
                        StoryBoard b = target(app, boards);
                        if (b != null && b.isPinned(rel)) {
                            b.unpin(rel);
                            StoryBoards.save(jf, b);
                            msg = app.getString(R.string.library_unpinned_board, b.name);
                            changed = true;
                        } else {
                            if (b == null) b = StoryBoards.create(jf, app.getString(R.string.library_board_default_name), System.currentTimeMillis());
                            StoryBoard.Card card = StoryBoards.pin(jf, b, rel);
                            if (card == null) {
                                msg = b.isFull() ? app.getString(R.string.storyboard_full, StoryBoard.MAX_CARDS)
                                        : app.getString(R.string.library_pin_not_file);
                            } else {
                                msg = app.getString(R.string.library_pinned_board, b.name, b.placeOf(card.id));
                                changed = true;
                            }
                        }
                        reload(jf);
                    }
                } catch (Exception e) {
                    FLog.w(TAG, "pin failed: " + rel, e);
                    msg = app.getString(R.string.library_pin_failed);
                }
                final String m = msg;
                final boolean ch = changed;
                main.post(() -> l.onDone(m, ch));
            });
        });
        actions.addView(row.view);
        // The words follow the board's real state once read (the sheet opens at once and never waits for disk).
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                List<StoryBoard> boards = StoryBoards.load(jf);
                StoryBoard b = target(app, boards);
                if (b == null || !b.isPinned(rel)) return;
                String words = app.getString(R.string.library_action_unpin_board, b.name);
                main.post(() -> { row.label.setText(words); SheetKit.label(row.view, words); });
            } catch (Exception e) {
                FLog.w(TAG, "boards not read for the sheet", e);
            }
        });
    }
}
