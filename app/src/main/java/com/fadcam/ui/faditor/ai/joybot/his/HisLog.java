package com.fadcam.ui.faditor.ai.joybot.his;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.SpeedSpan;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Joybot's own little history of a project (the owner, 12-23: "I'll be able to see exactly what things that I'm doing that
 * are mine versus his"): every request of his that changed it, with what each save changed ({@link ProjectDelta}), so any
 * of them can be taken back later while the person's work stays. Only his changes: whatever else happens to the project is
 * never written here.
 *
 * <p>Private to the app ({@code files/joybot/history/}), one file per project; it goes when the project does.</p>
 */
public final class HisLog {
    private HisLog() { }

    private static final String TAG = "JoybotHistory";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int KEEP = 60;
    /** What taking changes back needs, for one project; the oldest are let go first (their line stays). */
    private static final int ROOM = 4_000_000;

    /** One request of his. */
    public static final class Entry {
        @NonNull public final String id;
        public final long when;
        /** The person's words or the job's name, "" for none. */
        @NonNull public String asked = "";
        @NonNull public final List<UndoWords.Part> parts = new ArrayList<>();
        @NonNull final List<ProjectDelta.Op> ops = new ArrayList<>();
        /** What stood on the timeline when he was done: anything else came later. */
        @NonNull final List<String> stood = new ArrayList<>();
        /** The film's length he left, minus what it was. */
        long longer;
        /** Its {@link #ops} were let go to make room. */
        boolean old;

        Entry(@NonNull String id, long when) {
            this.id = id;
            this.when = when;
        }

        private JSONObject json() throws JSONException {
            JSONArray p = new JSONArray(), o = new JSONArray();
            for (UndoWords.Part x : parts) p.put(x.json());
            for (ProjectDelta.Op x : ops) o.put(x.json());
            return new JSONObject().put("id", id).put("when", when).put("asked", asked).put("parts", p).put("ops", o)
                    .put("stood", new JSONArray(stood)).put("longer", longer).put("old", old);
        }

        private static Entry of(JSONObject o) {
            Entry e = new Entry(o.optString("id"), o.optLong("when"));
            e.asked = o.optString("asked");
            e.longer = o.optLong("longer");
            e.old = o.optBoolean("old");
            JSONArray p = o.optJSONArray("parts"), q = o.optJSONArray("ops"), s = o.optJSONArray("stood");
            for (int i = 0; p != null && i < p.length(); i++) e.parts.add(UndoWords.Part.of(p.optJSONObject(i)));
            for (int i = 0; q != null && i < q.length(); i++) e.ops.add(ProjectDelta.Op.of(q.optJSONObject(i)));
            for (int i = 0; s != null && i < s.length(); i++) e.stood.add(s.optString(i));
            return e;
        }
    }

    // ── Markers: beside the project file, so whoever writes them says so ─────────────────────────────────────

    private static final ThreadLocal<List<List<Long>>> MARKS = new ThreadLocal<>();

    /** The save this thread does next also turns these markers into those. */
    public static void marks(@NonNull List<Long> before, @NonNull List<Long> after) {
        List<List<Long>> both = new ArrayList<>();
        both.add(new ArrayList<>(before));
        both.add(new ArrayList<>(after));
        MARKS.set(both);
    }

    private static final ThreadLocal<MarkerWorkspace.State[]> PAGES = new ThreadLocal<>();

    /** The same with names, colours and regions (R-ST9). */
    public static void marks(@NonNull MarkerWorkspace.State before, @NonNull MarkerWorkspace.State after) {
        PAGES.set(new MarkerWorkspace.State[]{before.copy(), after.copy()});
    }

    // ── Words: a change that knows its own name better than the project file shows ────────────────────────────

    private static final ThreadLocal<String[]> WORDS = new ThreadLocal<>();

    /** The save this thread does next is this: ("link", "Hat follows Bob, left hand"), done to {@code id}. */
    public static void words(@NonNull String noun, @NonNull String name, @NonNull String id) { WORDS.set(new String[]{noun, name, id}); }

    /** Whether the project's name now is the one his newest change gave it: then an undo takes it back as well. */
    public static boolean named(@NonNull Context c, @NonNull String projectId, @NonNull String name) {
        List<Entry> all = read(c, projectId);
        if (all.isEmpty()) return false;
        for (ProjectDelta.Op o : all.get(all.size() - 1).ops) {
            if (o.kind == ProjectDelta.Op.SET && o.path.size() == 1 && "name".equals(o.path.get(0))) return ProjectDelta.print(name).equals(o.now);
        }
        return false;
    }

    /** The save has happened (or not): {@link #marks} and {@link #words} were for that one only. */
    public static void done() {
        MARKS.remove();
        PAGES.remove();
        WORDS.remove();
    }

    // ── Writing it ───────────────────────────────────────────────────────────────────────────────────────────

    /** A save of his about to happen: its name for the undo step, and {@link #keep} once it really happened. */
    public static final class Saving {
        private final Context app;
        private final String projectId;
        private final Entry entry;
        private final boolean changed;

        private Saving(Context app, String projectId, Entry entry, boolean changed) {
            this.app = app;
            this.projectId = projectId;
            this.entry = entry;
            this.changed = changed;
        }

        /** "Joybot's 14 cuts and the transcript": everything this request has done so far. */
        @NonNull public String label() { return UndoWords.whose(entry.parts); }

        @NonNull public List<UndoWords.Part> parts() { return entry.parts; }

        public void keep() {
            if (!changed) return;
            synchronized (HisLog.class) {
                List<Entry> all = read(app, projectId);
                for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).id.equals(entry.id)) all.remove(i);
                all.add(entry);
                write(app, projectId, all);
            }
        }
    }

    /** What {@code request} is about to change, joined to what it changed before. Null when it can't be told. */
    @WorkerThread
    @Nullable
    public static Saving saving(@NonNull Context app, @NonNull String projectId, @NonNull String request, @NonNull String asked,
                                @Nullable String before, @Nullable String after) {
        if (before == null || after == null || request.isEmpty()) return null;
        try {
            List<List<Long>> marks = MARKS.get();
            JSONObject a = ProjectDelta.read(before, marks == null ? null : marks.get(0));
            JSONObject b = ProjectDelta.read(after, marks == null ? null : marks.get(1));
            MarkerWorkspace.State[] pages = PAGES.get();
            if (pages != null) {
                ProjectDelta.with(a, pages[0]);
                ProjectDelta.with(b, pages[1]);
            }
            List<ProjectDelta.Op> ops = ProjectDelta.between(a, b);
            Entry e = null;
            for (Entry x : read(app, projectId)) if (x.id.equals(request)) e = x;
            if (e == null) e = new Entry(request, System.currentTimeMillis());
            if (e.asked.isEmpty()) e.asked = plain(asked);
            UndoWords.add(e.parts, a, b, ops, WORDS.get());
            e.ops.addAll(ops);
            e.longer += length(b) - length(a);
            e.stood.clear();
            for (JSONObject o : things(b)) e.stood.add(o.optString("id"));
            return new Saving(app, projectId, e, !ops.isEmpty());
        } catch (Exception x) {
            FLog.w(TAG, "could not tell what changed: " + x);
            return null;
        }
    }

    /** "Joybot: “make it pop”" as "make it pop". */
    @NonNull
    static String plain(@NonNull String label) {
        String s = label.replaceFirst("^Joybot(: ?|$)", "").trim();
        return s.length() > 1 && s.startsWith("“") && s.endsWith("”") ? s.substring(1, s.length() - 1) : s;
    }

    /** What sits on the timeline beside the film: titles, sounds, pictures. */
    static List<JSONObject> things(JSONObject p) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject t = p.optJSONObject("timeline");
        for (String l : new String[]{"textOverlays", "audioClips", "overlayClips", "waveformOverlays", "spriteOverlays", "adjustmentLayers"}) {
            JSONArray a = t == null ? null : t.optJSONArray(l);
            for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        }
        return out;
    }

    static long length(JSONObject p) {
        JSONObject t = p.optJSONObject("timeline");
        JSONArray a = t == null ? null : t.optJSONArray("clips");
        long n = 0;
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject c = a.optJSONObject(i);
            if (c == null) continue;
            long ms = c.optLong("outPointMs") - c.optLong("inPointMs");
            JSONArray r = c.optJSONArray("removedSpans");
            for (int k = 0; r != null && k < r.length(); k++) if (r.optJSONArray(k) != null) ms -= r.optJSONArray(k).optLong(1) - r.optJSONArray(k).optLong(0);
            n += SpeedSpan.editorRound(c.optDouble("speedMultiplier", 1), ms);
        }
        return n;
    }

    // ── The file ─────────────────────────────────────────────────────────────────────────────────────────────

    /** His changes to this project, oldest first. */
    @WorkerThread
    @NonNull
    public static synchronized List<Entry> read(@NonNull Context app, @NonNull String projectId) {
        List<Entry> out = new ArrayList<>();
        File f = file(app, projectId);
        if (!f.isFile()) return out;
        try (InputStream in = new GZIPInputStream(new FileInputStream(f))) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            JSONArray a = new JSONArray(new String(b.toByteArray(), UTF8));
            for (int i = 0; i < a.length(); i++) out.add(Entry.of(a.getJSONObject(i)));
        } catch (Exception e) {
            FLog.w(TAG, "unreadable, starting afresh: " + e);
            out.clear();
        }
        return out;
    }

    /** Whether he has changed anything here that is still remembered. */
    public static boolean any(@NonNull Context app, @NonNull String projectId) { return file(app, projectId).isFile(); }

    private static void write(Context app, String projectId, List<Entry> all) {
        File f = file(app, projectId), t = new File(f.getPath() + ".new");
        try {
            while (all.size() > KEEP) all.remove(0);
            List<String> text = new ArrayList<>();
            int size = 0;
            for (int i = all.size() - 1; i >= 0; i--) {
                Entry e = all.get(i);
                String s = e.json().toString();
                if (size + s.length() > ROOM && !e.old) {
                    e.ops.clear();
                    e.stood.clear();
                    e.old = true;
                    s = e.json().toString();
                }
                size += s.length();
                text.add(s);
            }
            Collections.reverse(text);
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory() && dir.mkdirs()) FLog.i(TAG, "made " + dir.getName());
            try (OutputStream o = new GZIPOutputStream(new FileOutputStream(t))) {
                o.write('[');
                for (int i = 0; i < text.size(); i++) o.write(((i == 0 ? "" : ",") + text.get(i)).getBytes(UTF8));
                o.write(']');
            }
            if (!t.renameTo(f)) {   // Windows (the bench) won't rename onto a file that is there
                if (!f.delete() || !t.renameTo(f)) FLog.w(TAG, "could not replace the history file");
            }
            tidy(app, dir);
        } catch (Exception e) {
            FLog.w(TAG, "could not keep it: " + e);
        }
    }

    /** The histories of projects that are no longer there go. */
    private static void tidy(Context app, File dir) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(app);
        for (File f : all) {
            String n = f.getName();
            if (n.endsWith(".gz") && !st.exists(n.substring(0, n.length() - 3)) && !f.delete()) FLog.w(TAG, "could not delete " + n);
        }
    }

    private static File file(Context app, String projectId) {
        return new File(new File(app.getFilesDir(), "joybot/history"), projectId + ".gz");
    }
}
