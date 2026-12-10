package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.FileKind;

import java.util.List;

/**
 * The Library's own actions on one video, for the player and its Joybot (REB-REC, owner's picks 12-10: the old ⋮
 * sheet's actions now live in Joybot's chat). The same code the Library's card sheet runs, so a video shared,
 * opened in Studio, shown in detail or moved to Recently deleted from the player behaves exactly as from its card.
 */
public final class LibraryVideoActions {

    private LibraryVideoActions() {}

    /** What a move to Recently deleted says, and how to take it back (null when nothing moved). */
    public interface Trashed {
        void done(@NonNull String message, @Nullable Runnable undo);
    }

    /** A video known only by its link (opened from Records, Detect or a notification): enough for these actions. */
    @NonNull
    public static LibraryItem item(@NonNull Uri uri, @Nullable String name, @Nullable String captureCategory) {
        String n = name != null && !name.isEmpty() ? name : uri.getLastPathSegment();
        LibraryItem it = new LibraryItem("media:" + uri, LibraryKind.RECORDINGS, n != null ? n : "", 0L, -1L, false);
        it.fileKind = FileKind.VIDEO;
        it.uri = uri.toString();
        it.fileName = n;
        it.captureCategory = captureCategory;
        return it;
    }

    public static void share(@NonNull Context c, @NonNull LibraryItem it) { LibraryActions.share(c, it); }

    public static boolean canOpenInStudio(@NonNull LibraryItem it) { return LibraryActions.canOpenInStudio(it); }

    public static void openInStudio(@NonNull Context c, @NonNull LibraryItem it) { LibraryActions.openInStudio(c, it); }

    public static void showDetails(@NonNull Context c, @NonNull LibraryItem it) { LibraryActions.showDetails(c, it); }

    public static boolean canTrash(@NonNull LibraryItem it) { return LibraryActions.canTrash(it); }

    /** Moves it to Recently deleted (the caller has already asked); the undo puts it back where it was. */
    public static void trash(@NonNull Context c, @NonNull LibraryItem it, @NonNull Trashed done) {
        final Context app = c.getApplicationContext();
        LibraryActions.trash(c, it, (message, changed, added) -> {
            Runnable undo = changed && !added.isEmpty() ? () -> putBack(app, added) : null;
            done.done(message, undo);
        });
    }

    private static void putBack(@NonNull Context app, @NonNull List<com.fadcam.model.TrashItem> added) {
        LibraryActions.undoTrash(app, added, (message, changed) ->
                com.fadcam.ui.dialogkit.JoyToast.makeText(app, message, android.widget.Toast.LENGTH_SHORT).show());
    }
}
