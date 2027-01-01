package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 12-23: the exports asked for and not ended yet, kept on disk with their project copies. When Android ends the export
 * process halfway (short of memory, a crash in a driver), it starts the service again with nothing in hand; this list is
 * what the service carries on from. A long film's finished parts are found again by their keys, so only the rest is made.
 *
 * <p>Each ending takes its export off the list. After {@link #MOST_TRIES} restarts it is left alone: something in that
 * film ends the process every time, and the person is told instead.</p>
 */
final class ExportCarryOn {
    private static final String TAG = "ExportCarryOn";
    static final int MOST_TRIES = 2;
    /** STU-exportretry, on a job's own entry: its one second try has begun. It goes along when the process dies. */
    static final String ONCE_MORE = "once_more";
    /** With it, as "0,3": the parts of a long film that stopped in the first try (each has one try left). */
    static final String ONCE_MORE_PARTS = "once_more_parts";

    private ExportCarryOn() { }

    private static File file(Context c) { return new File(c.getFilesDir(), "faditor/export_carry_on.json"); }

    /** An export was asked for. */
    static synchronized void add(@NonNull Context c, @NonNull Intent start) {
        JSONObject o = read(c);
        JSONArray jobs = o.optJSONArray("jobs");
        if (jobs == null) jobs = new JSONArray();
        jobs.put(start.toUri(0));   // its words, numbers and switches; lists (timing runs only) are left out
        write(c, jobs, o.optInt("tries", 0));
    }

    /** The export of this project copy ended, whichever way: off the list, and the copy goes. */
    static synchronized void ended(@NonNull Context c, @Nullable String snapshotPath) {
        if (snapshotPath == null) return;
        drop(c, snapshotPath);
        //noinspection ResultOfMethodCallIgnored
        new File(snapshotPath).delete();
    }

    /** Off the list; the copy stays (it could not be read, and is the evidence). */
    static synchronized void drop(@NonNull Context c, @Nullable String snapshotPath) {
        if (snapshotPath == null) return;
        JSONArray left = new JSONArray();
        for (Intent i : jobs(c)) if (!snapshotPath.equals(snapshotOf(i))) left.put(i.toUri(0));
        write(c, left, 0);
    }

    /** Nothing is to be carried on (cancelled, or the person has been told and it is theirs to start again). */
    static synchronized void forget(@NonNull Context c) {
        for (Intent i : jobs(c)) {
            String s = snapshotOf(i);
            //noinspection ResultOfMethodCallIgnored
            if (s != null) new File(s).delete();
        }
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
    }

    /**
     * The service was started again after its process died: the exports to go on with, oldest first, and the list is
     * emptied (each start puts itself back). Empty when there are none, or this has been tried often enough.
     */
    @NonNull
    static synchronized List<Intent> take(@NonNull Context c) {
        int tries = read(c).optInt("tries", 0);
        List<Intent> jobs = jobs(c);
        if (jobs.isEmpty() || tries >= MOST_TRIES) return new ArrayList<>();
        write(c, new JSONArray(), tries + 1);
        return jobs;
    }

    /**
     * STU-exportretry: may this export be tried once more? True the first time only, and written down before it is
     * answered; false when it was asked before, the export is not on the list, or the list could not be written.
     */
    static synchronized boolean onceMore(@NonNull Context c, @Nullable String snapshotPath, @NonNull String parts) {
        if (snapshotPath == null) return false;
        boolean marked = false;
        JSONArray all = new JSONArray();
        for (Intent i : jobs(c)) {
            if (snapshotPath.equals(snapshotOf(i))) {
                if (i.getBooleanExtra(ONCE_MORE, false)) return false;
                i.putExtra(ONCE_MORE, true).putExtra(ONCE_MORE_PARTS, parts);
                marked = true;
            }
            all.put(i.toUri(0));
        }
        return marked && write(c, all, read(c).optInt("tries", 0));
    }

    /** This export's start request, off the list (starting it puts it back), or null. */
    @Nullable
    static synchronized Intent takeOne(@NonNull Context c, @Nullable String snapshotPath) {
        Intent one = null;
        JSONArray left = new JSONArray();
        for (Intent i : jobs(c)) {
            if (one == null && snapshotPath != null && snapshotPath.equals(snapshotOf(i))) one = i;
            else left.put(i.toUri(0));
        }
        if (one != null) write(c, left, read(c).optInt("tries", 0));
        return one;
    }

    static synchronized boolean any(@NonNull Context c) { return !jobs(c).isEmpty(); }

    private static String snapshotOf(Intent i) { return i.getStringExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH); }

    private static List<Intent> jobs(Context c) {
        List<Intent> out = new ArrayList<>();
        JSONArray a = read(c).optJSONArray("jobs");
        for (int i = 0; a != null && i < a.length(); i++) {
            try {
                Intent it = Intent.parseUri(a.getString(i), 0);
                String s = snapshotOf(it);
                if (s != null && new File(s).isFile()) out.add(it);
            } catch (Exception e) {
                FLog.w(TAG, "an export on the list could not be read", e);
            }
        }
        return out;
    }

    private static JSONObject read(Context c) {
        File f = file(c);
        if (!f.isFile()) return new JSONObject();
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0;
            for (int n; off < b.length && (n = in.read(b, off, b.length - off)) > 0; ) off += n;
            return new JSONObject(new String(b, 0, off, StandardCharsets.UTF_8));
        } catch (Exception e) {
            FLog.w(TAG, "the list could not be read", e);
            return new JSONObject();
        }
    }

    private static boolean write(Context c, JSONArray jobs, int tries) {
        File f = file(c), t = new File(f.getPath() + ".new");
        try {
            //noinspection ResultOfMethodCallIgnored
            f.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(t)) {
                o.write(new JSONObject().put("jobs", jobs).put("tries", tries).toString().getBytes(StandardCharsets.UTF_8));
            }
            if (t.renameTo(f)) return true;
            FLog.w(TAG, "the list could not be saved");
        } catch (Exception e) {
            FLog.w(TAG, "the list could not be saved", e);
        }
        return false;
    }
}
