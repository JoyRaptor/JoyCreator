package com.fadcam.doc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Notices when a document a room is showing was saved by something else: Obsidian beside the app in split screen, a sync, or
 * another room. Every room that shows a document has one (owner, 12-23: edit the file in another app while it is open here).
 *
 * <p>While the room is in front its files are asked for their size and time every {@link #EVERY_MS} on the folder thread
 * (a query each, nothing read); coming back to the room asks at once, so a change made behind it is seen too. The room is
 * told on the main thread and reads the file itself.</p>
 */
public final class DocWatch {

    /** The room: which documents it shows now (main thread), and what to do when one changed (main thread). */
    public interface Room {
        @NonNull Collection<String> documents();
        void changed(@NonNull String rel);
    }

    private static final String TAG = "DocWatch";
    static final long EVERY_MS = 2000L;

    private final Context app;
    private final Room room;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Stamps stamps = new Stamps();
    private boolean on, asking;
    private final Runnable look = this::look;

    public DocWatch(@NonNull Context c, @NonNull Room room) {
        app = c.getApplicationContext();
        this.room = room;
    }

    /** The room is in front. */
    public void start() {
        if (on) return;
        on = true;
        look();
    }

    /** The room left the front; what was seen is remembered, so coming back notices a change made meanwhile. */
    public void stop() {
        on = false;
        main.removeCallbacks(look);
    }

    private void look() {
        main.removeCallbacks(look);
        if (!on) return;
        final List<String> files = new ArrayList<>(room.documents());
        if (files.isEmpty() || asking) { main.postDelayed(look, EVERY_MS); return; }
        asking = true;
        JoyFolderHome.io().execute(() -> {
            final List<String> changed = new ArrayList<>();
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    for (String rel : files) {
                        JoyFs.Entry e = jf.fs.stat(rel);
                        if (e != null && stamps.changed(rel, e.size, e.modified)) changed.add(rel);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "could not look at the open documents", e);
            }
            main.post(() -> {
                asking = false;
                for (String rel : changed) {
                    Log.i(TAG, "changed outside: " + rel);
                    room.changed(rel);
                }
                if (on) main.postDelayed(look, EVERY_MS);
            });
        });
    }

    /** What each file looked like last time. A file seen for the first time, or gone for now, is not a change. */
    static final class Stamps {
        private final Map<String, long[]> seen = new HashMap<>();

        synchronized boolean changed(@NonNull String rel, long size, long modified) {
            long[] was = seen.put(rel, new long[]{size, modified});
            return was != null && (was[0] != size || was[1] != modified);
        }
    }
}
