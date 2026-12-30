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
        return item(uri, name, captureCategory, FileKind.VIDEO);
    }

    private static LibraryItem item(Uri uri, @Nullable String name, @Nullable String captureCategory, FileKind what) {
        String n = name != null && !name.isEmpty() ? name : uri.getLastPathSegment();
        LibraryItem it = new LibraryItem("media:" + uri, LibraryClassifier.ofLink(what), n != null ? n : "", 0L, -1L, false);
        it.fileKind = what;
        it.uri = uri.toString();
        it.thumb = it.uri;
        it.fileName = n;
        it.captureCategory = captureCategory;
        return it;
    }

    /** A file known only by its link and type (another app's "open with", LIB-v4): a sound or a video. */
    @NonNull
    public static LibraryItem item(@NonNull Uri uri, @Nullable String name, @Nullable String captureCategory,
                                   @Nullable String mime) {
        FileKind what = FileKind.VIDEO;
        if (mime != null && mime.startsWith("audio/")) {
            what = FileKind.AUDIO;
        } else if (mime != null && mime.startsWith("image/")) {
            what = FileKind.IMAGE;
        } else if (mime == null && n(name) != null) {
            FileKind k = FileKind.of(n(name));
            if (k == FileKind.AUDIO || k == FileKind.IMAGE) what = k;
        }
        return item(uri, name, captureCategory, what);
    }

    @Nullable private static String n(@Nullable String s) { return s == null || s.isEmpty() ? null : s; }

    public static void share(@NonNull Context c, @NonNull LibraryItem it) { LibraryActions.share(c, it); }

    /** The share itself, for a caller that opens the sheet its own way (Joybot); null with the words for why not. Off the main thread where it can be. */
    @Nullable
    public static android.content.Intent toSend(@NonNull Context app, @NonNull LibraryItem it, @NonNull int[] whyNot) {
        return LibraryActions.toSend(app, it, whyNot);
    }

    /** What a rename or move did: words for the person, and the file's card now (null when nothing changed). */
    public interface Moved {
        void done(@NonNull String message, @Nullable LibraryItem now);
    }

    /** LIB-v5: a file of the Joy Creator folder (a recording, an export, a sound): renamed and moved as a file. */
    public static boolean canRenameOrMove(@NonNull LibraryItem it) { return LibraryMoves.isPlainFile(it); }

    /** The Library's own name field, in a sheet over the caller; the rename runs when a new name is typed. */
    public static void askRename(@NonNull Context c, @NonNull LibraryItem it, @NonNull Moved done) {
        LibraryItemSheet.renameOnly(c, it, name -> LibraryActions.renameFile(c, it, name, done::done));
    }

    /** Joybot (R-LI3): the name he was given, straight away; {@code undo} takes it back, with everything that uses the file. */
    public static void rename(@NonNull Context c, @NonNull LibraryItem it, @NonNull String name, @NonNull Moved done) {
        LibraryActions.renameFile(c, it, name, done::done);
    }

    /** Joybot (R-LI3): into this folder ("" is the top), straight away. */
    public static void move(@NonNull Context c, @NonNull LibraryItem it, @NonNull String dir, @NonNull Moved done) {
        LibraryActions.move(c, it, dir, done::done);
    }

    /** A file renamed or moved goes back to its old name and place; {@code then} hears whether it did. */
    public static void back(@NonNull Context c, @NonNull LibraryItem was, @NonNull LibraryItem now, @NonNull java.util.function.BiConsumer<String, Boolean> then) {
        LibraryActions.backTo(was.folderPath, now.folderPath).run(c, then::accept);
    }

    /** The Library's Move to sheet over the caller. */
    public static void askMove(@NonNull Context c, @NonNull LibraryItem it, @NonNull Moved done) {
        LibraryMoveSheet.show(c, it, done::done);
    }

    /** The Library, scrolled to this card and lit briefly. */
    public static void showInLibrary(@NonNull android.app.Activity a, @NonNull LibraryItem it) {
        ExportNotice.showInLibrary(a, it.key);
    }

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
