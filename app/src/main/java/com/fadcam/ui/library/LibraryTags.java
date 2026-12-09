package com.fadcam.ui.library;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * Changing project tags from the app: {@link ProjectTagsFile#update} on the folder's own thread, the answer
 * back on the main thread. One call is one press, written at once (W1-P082).
 */
final class LibraryTags {

    interface Done {
        /** On the main thread: the tags after the change, or null with a plain sentence why not. */
        void onDone(@Nullable ProjectTags tags, @Nullable String problem);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LibraryTags() {}

    static void change(@NonNull Context c, @NonNull ProjectTagsFile.Change change, @NonNull Done done) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            ProjectTags tags = null;
            String why = null;
            try {
                JoyFolder jf = JoyFolderHome.isReachable(app) ? JoyFolderHome.open(app) : null;
                if (jf == null) why = app.getString(R.string.library_tags_no_folder);
                else tags = ProjectTagsFile.update(jf, change, System.currentTimeMillis());
            } catch (Exception e) {
                FLog.w("LibraryTags", "tags not saved", e);
                why = app.getString(R.string.library_tags_failed);
            }
            final ProjectTags t = tags;
            final String w = why;
            MAIN.post(() -> done.onDone(t, w));
        });
    }

    /** After a project rename: its line in Tags.json follows, so the file stays readable. Quiet. */
    static void renamed(@NonNull Context c, @NonNull LibraryItem it, @NonNull String newName) {
        if (it.projectId == null || it.tags.isEmpty()) return;
        final String id = it.projectId, old = ProjectTags.nameFor(it);
        change(c, t -> t.renamed(id, old, newName), (t, why) -> { });
    }
}
