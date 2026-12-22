package com.fadcam.ui.library;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Versions;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.StudioDialog;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * P084: Library › an item › "Earlier versions". The folder keeps the copy a save replaced (at most one every ten
 * minutes, the newest twenty; {@link Versions}); this lists them and brings one back as a NEW item beside the
 * current one, so nothing current is overwritten and the two can be compared.
 */
final class EarlierVersionsSheet {

    private EarlierVersionsSheet() {}

    /** Offered for the person's work and supplies that live in the folder. */
    static boolean applies(@NonNull LibraryItem it) {
        return it.folderPath != null && !it.folderPath.isEmpty() && Versions.keeps(it.folderPath);
    }

    static void show(@NonNull Context c, @NonNull LibraryItem it, @NonNull KeptCopiesSheet.Done done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final String rel = it.folderPath;
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            List<Versions.Version> list = null;
            try {
                if (jf != null) list = Versions.list(jf.fs, rel);
            } catch (Exception ignored) {
            }
            final List<Versions.Version> found = list;
            main.post(() -> {
                if (c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed())) return;
                if (found == null) { done.done(app.getString(com.fadcam.R.string.versions_no_folder), false); return; }
                if (found.isEmpty()) {
                    done.done(app.getString(com.fadcam.R.string.versions_none), false);
                    return;
                }
                DateFormat when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
                CharSequence[] labels = new CharSequence[found.size()];
                for (int i = 0; i < found.size(); i++) labels[i] = when.format(new Date(found.get(i).at));
                StudioDialog.builder(c).kind(DialogKind.PICK)
                        .setTitle(c.getString(com.fadcam.R.string.versions_title, it.name))
                        .setItems(labels, (d, which) -> confirm(c, it, found.get(which), labels[which], done))
                        .setNegativeButton(com.fadcam.R.string.versions_close, null)
                        .show();
            });
        });
    }

    private static void confirm(@NonNull Context c, @NonNull LibraryItem it, @NonNull Versions.Version v,
                                @NonNull CharSequence label, @NonNull KeptCopiesSheet.Done done) {
        final Context app = c.getApplicationContext();
        StudioDialog.builder(c).kind(DialogKind.YES_NO)
                .setTitle(c.getString(com.fadcam.R.string.versions_confirm_title, label))
                .setMessage(c.getString(com.fadcam.R.string.versions_confirm_body, it.name))
                .setPositiveButton(com.fadcam.R.string.versions_confirm_go, (d, w) -> JoyFolderHome.io().execute(() -> {
                    String made = null;
                    try {
                        JoyFolder jf = JoyFolderHome.open(app);
                        if (jf != null) made = Versions.restoreAsCopy(jf, v, it.folderPath);
                    } catch (Exception ignored) {
                    }
                    final String name = made == null ? null : com.fadcam.joyfolder.Placement.nameOf(made);
                    new Handler(Looper.getMainLooper()).post(() -> done.done(name == null
                            ? app.getString(com.fadcam.R.string.versions_failed)
                            : app.getString(com.fadcam.R.string.versions_done, name), name != null));
                }))
                .setNegativeButton(com.fadcam.R.string.versions_cancel, null)
                .show();
    }
}
