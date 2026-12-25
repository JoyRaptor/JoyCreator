package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.HalfRename;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * Work in the Joy Creator folder that the app was closed in the middle of (LIB-KILL, 12-24), written down before it starts
 * and crossed out when it is done, so the next start can finish it or say what came of it:
 *
 * <ul>
 *   <li>a rename or move: everything that uses the file still has to be pointed at its new place;</li>
 *   <li>a share-in: how many of the files came in, since the card that would have said so went with the app.</li>
 * </ul>
 */
public final class HalfDone {
    private static final String TAG = "HalfDone";
    private static final String PREFS = "joy_half_done";
    private static final String RENAME = "rename", LINK = "rename_link", SHARE_ALL = "share_all", SHARE_IN = "share_in", SHARE_DIRS = "share_dirs";
    private static final long RUN_BEGAN = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime());

    /** Written by this run of the app: not left over from one that was closed. */
    private static volatile boolean sharing;
    private static boolean looked;

    private HalfDone() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ── a rename or move ─────────────────────────────────────────────────

    /** Folder thread, before the file gets its new name. On the disk when this returns: a killed app keeps nothing else. */
    public static void renameStarts(@NonNull Context c, @NonNull JoyFolder jf, @NonNull String from, @Nullable String oldRef) {
        finishRename(c, jf);
        try {
            prefs(c).edit().putString(RENAME, HalfRename.note(jf, from)).putString(LINK, oldRef).commit();
        } catch (Exception e) {
            Log.w(TAG, "no note of the rename of " + from, e);   // the rename itself can still go well
        }
    }

    /** Everything follows, or nothing moved. */
    public static void renameDone(@NonNull Context c) {
        prefs(c).edit().remove(RENAME).remove(LINK).commit();
    }

    /** Folder thread: a rename that was cut short is finished. Nothing to do costs one look at the notes. */
    public static void finishRename(@NonNull Context c, @NonNull JoyFolder jf) {
        String note = prefs(c).getString(RENAME, null);
        if (note == null) return;
        try {
            String to = HalfRename.after(jf, note), from = HalfRename.from(note);
            if (to != null) FileRenamed.follow(c, jf, from, to, prefs(c).getString(LINK, null));
            Log.i(TAG, "LIB-KILL: the rename of " + from + (to == null ? " had not moved it" : " was finished: " + to));
            renameDone(c);
        } catch (Exception e) {
            Log.w(TAG, "a rename cut short is not finished yet", e);   // the folder is away: the note waits
        }
    }

    // ── files shared in ──────────────────────────────────────────────────

    /** Folder thread. */
    static void shareStarts(@NonNull Context c, int files) {
        clearHalfCopies(c);
        sharing = true;
        prefs(c).edit().putInt(SHARE_ALL, files).putInt(SHARE_IN, 0).commit();
    }

    /** Files go into this folder: where a half copy would be left. */
    static void shareInto(@NonNull Context c, @NonNull java.util.Collection<String> dirs) {
        prefs(c).edit().putStringSet(SHARE_DIRS, new java.util.HashSet<>(dirs)).commit();
    }

    /** Folder thread: what a share-in cut short left half copied. */
    private static void clearHalfCopies(@NonNull Context c) {
        java.util.Set<String> dirs = prefs(c).getStringSet(SHARE_DIRS, null);
        if (dirs == null || sharing) return;
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return;   // the folder is away: next time
        try {
            for (String d : dirs) {
                int n = jf.clearHalfCopies(d, RUN_BEGAN);
                if (n > 0) Log.i(TAG, "LIB-KILL: " + n + " half copy cleared from '" + d + "'");
            }
            prefs(c).edit().remove(SHARE_DIRS).commit();
        } catch (Exception e) {
            Log.w(TAG, "half copies not cleared yet", e);
        }
    }

    /** So many are in the folder now. */
    static void shareCame(@NonNull Context c, int in) {
        prefs(c).edit().putInt(SHARE_IN, in).commit();
    }

    /** The card has the result now. */
    static void shareDone(@NonNull Context c) {
        prefs(c).edit().remove(SHARE_ALL).remove(SHARE_IN).remove(SHARE_DIRS).commit();
        sharing = false;
    }

    // ── the next start ───────────────────────────────────────────────────

    /** Main thread, when the app opens: once a run, and nothing at all when the last one ended well. */
    public static void lookBack(@NonNull Context c) {
        if (looked) return;
        looked = true;
        final Context app = c.getApplicationContext();
        SharedPreferences p = prefs(app);
        final int all = sharing ? 0 : p.getInt(SHARE_ALL, 0), in = p.getInt(SHARE_IN, 0);
        if (all > 0) {
            p.edit().remove(SHARE_ALL).remove(SHARE_IN).apply();
            String said = in >= all ? app.getString(R.string.half_share_all, all)
                    : in == 0 ? app.getString(R.string.half_share_none) : app.getString(R.string.half_share_some, in, all);
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> com.fadcam.ui.dialogkit.JoyToast.makeText(app, said, Toast.LENGTH_LONG).show(), 1500);
        }
        if (p.contains(RENAME) || p.contains(SHARE_DIRS)) {
            JoyFolderHome.io().execute(() -> {
                clearHalfCopies(app);
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) finishRename(app, jf);
            });
        }
    }
}
