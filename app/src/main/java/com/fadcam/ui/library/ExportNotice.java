package com.fadcam.ui.library;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;

/**
 * LIB-x1 (owner 12-16: "I want a one-click option to watch what just exported or jump to it in the Library"): the
 * export-finished notice every room shows, with <b>Watch</b> (the app's own player or viewer, as the Library opens
 * it) and <b>Show in Library</b> (the Library, scrolled to the new card and lighting it). Main thread.
 */
public final class ExportNotice {

    private static final String TAG = "ExportNotice";

    private ExportNotice() { }

    /**
     * Show the notice for a finished file. {@code output} is its address: a content link, a file link or a plain
     * path. With no address (an export that could not say where it went) the plain notice shows.
     */
    public static void show(@NonNull Activity a, @NonNull CharSequence words, @NonNull JoyBanner.Kind kind,
                            @Nullable String output) {
        find(a, output, it -> showWith(a, words, kind, it, false),
                () -> JoyToast.makeText(a, words, Toast.LENGTH_LONG).kind(kind).show());
    }

    /** As {@link #show}, with <b>Share</b> in front of the two: a finished title, a MusicScape video (owner, 12-23: 4B, 5B). */
    public static void showToShare(@NonNull Activity a, @NonNull CharSequence words, @NonNull JoyBanner.Kind kind,
                                   @Nullable String output) {
        find(a, output, it -> showWith(a, words, kind, it, true),
                () -> JoyToast.makeText(a, words, Toast.LENGTH_LONG).kind(kind).show());
    }

    /** The finished file's card as soon as it is known, however long that takes while this screen lives. Main thread. */
    public static void whenFound(@NonNull Activity a, @Nullable String output,
                                 @NonNull java.util.function.Consumer<LibraryItem> then) {
        find(a, output, then, () -> { });
    }

    /**
     * {@code found} once the file's card is known; {@code notYet} once, when it is not known within 2 s or never can be.
     * A folder export is known here by its name only: the export's process tells this one where the file is a moment apart
     * from "finished", and a slow device takes many seconds over it. So this keeps asking the shelf (a map lookup) for as
     * long as the screen lives, and looks in the folder itself after 2 s, then 4, 8, 16..., in case the news was lost.
     */
    private static void find(@NonNull Activity a, @Nullable String output,
                             @NonNull java.util.function.Consumer<LibraryItem> found, @NonNull Runnable notYet) {
        LibraryItem it = itemFor(output);
        if (it != null) { found.accept(it); return; }
        if (!waitsForFolder(output)) { notYet.run(); return; }
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            private long waited, lookAt = 2_000L;

            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                LibraryItem card = itemFor(output);
                if (card != null) { found.accept(card); return; }
                long step = waited < 2_000L ? 100L : 500L;
                waited += step;
                if (waited >= lookAt) {
                    if (lookAt == 2_000L) notYet.run();
                    lookAt *= 2;
                    LibraryArrivals.lookFor(a, output);
                }
                main.postDelayed(this, step);
            }
        }, 100L);
    }

    /** A name with no folder or scheme: a Joy Creator folder export, reported by name. */
    private static boolean waitsForFolder(@Nullable String output) {
        return output != null && !output.isEmpty() && !output.contains("/") && !output.contains(":");
    }

    private static void showWith(@NonNull Activity a, @NonNull CharSequence words, @NonNull JoyBanner.Kind kind,
                                 @NonNull LibraryItem card, boolean share) {
        FLog.d(TAG, "notice for " + card.key + " (" + card.uri + ")");
        JoyToast t = JoyToast.makeText(a, words, Toast.LENGTH_LONG).kind(kind);
        if (share) t.first(a.getString(R.string.library_export_share), () -> share(a, card));
        t.action(a.getString(word(card)),
                        () -> watch(a, card))
                .action2(a.getString(R.string.library_export_show), () -> showInLibrary(a, card))
                .show();
    }

    /** The first button's word (JBO-12). */
    public static int word(@NonNull LibraryItem card) {
        switch (card.exportVerb()) {
            case LOOK: return R.string.library_export_look;
            case WATCH: return R.string.library_export_watch;
            case PLAY: return R.string.library_export_play;
            default: return R.string.library_export_open;
        }
    }

    public static void watch(@NonNull Activity a, @NonNull LibraryItem card) {
        FLog.d(TAG, "watch " + card.key);
        if (!LibraryOpener.open(a, card)) JoyToast.error(a, R.string.library_open_failed, Toast.LENGTH_SHORT).show();
    }

    /** Android's share sheet for the finished file. */
    public static void share(@NonNull Activity a, @NonNull LibraryItem card) {
        FLog.d(TAG, "share " + card.key);
        LibraryActions.share(a, card);
    }

    /** The Library over the lobby, the new card scrolled to and lit. The room stays where it was, under it. */
    public static void showInLibrary(@NonNull Activity a, @NonNull LibraryItem card) {
        showInLibrary(a, card.key);
    }

    /** The Library, scrolled to the card with this key and lit briefly (the voice recorder, the player: LIB-v1/v3). */
    public static void showInLibrary(@NonNull Activity a, @NonNull String key) {
        FLog.d(TAG, "show in library " + key);
        LibraryFocus.request(key);
        Intent i = new Intent(a, com.fadcam.MainActivity.class)
                .putExtra("open_overlay", "library")
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        // the player opened from another app's "Open with" lives in that app's task: the Library is in ours (LIB-v4)
        if (!inOwnTask(a)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.startActivity(i);
    }

    /** True when the screen is in one of Joy Creator's own tasks (not another app's, as an "Open with" viewer is). */
    private static boolean inOwnTask(@NonNull Activity a) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) a.getSystemService(android.content.Context.ACTIVITY_SERVICE);
            if (am == null) return true;
            for (android.app.ActivityManager.AppTask t : am.getAppTasks()) {
                android.app.ActivityManager.RecentTaskInfo info = t.getTaskInfo();
                @SuppressWarnings("deprecation") int id = info == null ? -1
                        : android.os.Build.VERSION.SDK_INT >= 29 ? info.taskId : info.id;
                if (id == a.getTaskId()) return true;
            }
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * The card for a finished file: the Library's own when the file joined the folder this run (same key, so
     * "Show in Library" finds it), else one made from the address (app storage, a folder outside Joy Creator).
     */
    @Nullable
    static LibraryItem itemFor(@Nullable String output) {
        if (output == null || output.isEmpty()) return null;
        // A folder export comes as its name alone (the Studio), or as its document link.
        LibraryItem known = LibraryShelf.get().find(LibraryArrivals.keyOfUri(output));
        if (known != null) return known;
        if (!output.contains("/") && !output.contains(":")) return null;   // a bare name nothing placed: no address
        String link = output.startsWith("/") ? Uri.fromFile(new File(output)).toString() : output;
        String key = LibraryArrivals.keyOfUri(link);
        String name = Uri.parse(link).getLastPathSegment();
        if (name == null) name = "";
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        FileKind fk = FileKind.of(name);
        if (fk != FileKind.VIDEO && fk != FileKind.IMAGE && fk != FileKind.AUDIO) return null;
        LibraryItem it = new LibraryItem(key != null ? key : "file:" + link, LibraryKind.EXPORTS,
                FileKind.baseOf(name), System.currentTimeMillis(), 0L, false);
        it.fileKind = fk;
        it.fileName = name;
        it.uri = link;
        if (fk != FileKind.AUDIO) it.thumb = link;
        return it;
    }
}
