package com.fadcam.ui.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.util.HashSet;
import java.util.Set;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A project's layer count and running time: the two numbers the lobby's hero shows under the last
 * project ("6 LAYERS · 0:47"), so a project reads the same on the front door and in the Library.
 *
 * <p>Knowing them means parsing the whole project, which can run to megabytes. So they are read in
 * the Library's slow pass, never before its first paint, and kept for as long as the project stays
 * as it is: each answer is filed under the project's last save time. Parsing goes through
 * {@link ProjectStorage#fromJson}, which only reads; {@code load} also heals and migrates the file
 * on disk, and a list has no business writing to a project.</p>
 */
final class ProjectFacts {

    private static final String TAG = "LibraryFacts";

    /** What one save of a project holds; -1 where it could not be read. */
    static final class Facts {
        final long stamp;
        final int layers;
        final long durationMs;
        /**
         * What the project takes up (SHELL-26, 11-13): its own working copy in the app plus every distinct file
         * its clips and sounds use, wherever they live. A file two projects share counts in both, so these do
         * not add up to the phone's total (Space has that). -1 when unknown.
         */
        final long bytes;
        /** Voiceovers recorded in it ({@link ProjectVoiceovers}), and what they take up; -1 when unknown. */
        final int voiceovers;
        final long voiceoverBytes;
        /** The words of its titles, and the words spoken in what its clips use; null when there are none (search). */
        Find.Words written, spoken;
        /** Each source it has a transcript of, by its link: the whole of what is said there. */
        final Map<String, Find.Words> bySource = new java.util.HashMap<>();

        Facts(long stamp, int layers, long durationMs, long bytes) {
            this(stamp, layers, durationMs, bytes, -1, -1);
        }

        Facts(long stamp, int layers, long durationMs, long bytes, int voiceovers, long voiceoverBytes) {
            this.stamp = stamp;
            this.layers = layers;
            this.durationMs = durationMs;
            this.bytes = bytes;
            this.voiceovers = voiceovers;
            this.voiceoverBytes = voiceoverBytes;
        }
    }

    /** Project id to the facts of its last save read. Lives as long as the app does. */
    private static final Map<String, Facts> KNOWN = new ConcurrentHashMap<>();

    private ProjectFacts() {}

    /** The facts of this exact save, when already read; else null. Cheap, any thread. */
    @Nullable
    static Facts known(@NonNull ProjectStorage.ProjectSummary p) {
        Facts f = KNOWN.get(p.id);
        return f != null && f.stamp == p.lastModified ? f : null;
    }

    /** Read every project whose current save is not known yet. Slow: the Library's reading thread only. */
    static void read(@NonNull Context c, @NonNull ProjectStorage storage,
                     @NonNull List<ProjectStorage.ProjectSummary> projects) {
        for (ProjectStorage.ProjectSummary p : projects) {
            if (known(p) == null) KNOWN.put(p.id, readOne(c, storage, p));
        }
    }

    @NonNull
    private static Facts readOne(@NonNull Context c, @NonNull ProjectStorage storage,
                                 @NonNull ProjectStorage.ProjectSummary p) {
        long own = sizeOf(storage.projectDir(p.id));
        try {
            File json = new File(storage.projectDir(p.id), PartsReader.PROJECT_JSON);
            FaditorProject project = json.isFile() ? storage.fromJson(PartsReader.readText(json)) : null;
            Timeline t = project == null ? null : project.getTimeline();
            if (t != null) {
                // "Layers" as the lobby counts them: everything stacked ON the main track. The
                // track's own clips are the movie, not a layer of it.
                int layers = t.getOverlayClips().size() + t.getTextOverlays().size()
                        + t.getSpriteOverlays().size() + t.getAudioClips().size()
                        + t.getAdjustmentLayers().size() + t.getWaveformOverlays().size();
                Set<String> media = new HashSet<>();
                for (com.fadcam.ui.faditor.model.Clip k : t.getClips()) add(media, k.getSourceUri());
                for (com.fadcam.ui.faditor.model.Clip k : t.getOverlayClips()) add(media, k.getSourceUri());
                for (com.fadcam.ui.faditor.model.AudioClip k : t.getAudioClips()) add(media, k.getSourceUri());
                long bytes = own;
                for (String u : media) bytes += Math.max(0L, sizeOf(c, Uri.parse(u)));
                // A project's voiceovers, shown with it (FILE-d second half): each recording once.
                Set<String> voices = new HashSet<>();
                for (com.fadcam.ui.faditor.model.AudioClip k : t.getAudioClips()) {
                    Uri u = k.getSourceUri();
                    if (u != null && ProjectVoiceovers.isVoiceover(k.getLabel(), u.toString())) voices.add(u.toString());
                }
                long voiceBytes = 0L;
                for (String u : voices) voiceBytes += Math.max(0L, sizeOf(c, Uri.parse(u)));
                Facts facts = new Facts(p.lastModified, layers, t.getTotalDurationMs(), bytes, voices.size(), voiceBytes);
                try {
                    readWords(t, facts);
                } catch (Throwable e) {
                    FLog.w(TAG, "no words of " + p.id, e);
                }
                return facts;
            }
        } catch (Throwable e) {
            // A project too big or too broken to parse still has a name, a picture and an age.
            FLog.w(TAG, "no layers or running time for " + p.id, e);
        }
        // Filed as unknown, so it is not parsed again until the project is next saved.
        return new Facts(p.lastModified, -1, -1, own);
    }

    /** The words a person may remember a project by: what its titles say and what is said in it. */
    private static void readWords(@NonNull Timeline t, @NonNull Facts into) {
        StringBuilder titles = new StringBuilder();
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : t.getTextOverlays()) {
            if (o.getText() != null) titles.append(o.getText()).append(' ');
        }
        if (titles.toString().trim().length() > 0) into.written = new Find.Words(titles.toString());
        Set<String> said = new java.util.LinkedHashSet<>();
        for (com.fadcam.ui.faditor.model.Clip k : t.getClips()) {
            hear(k.getTranscripts(), k.getActiveTranscriptIndex(), k.getInPointMs(), k.getOutPointMs(), k.getSourceUri(), said, into);
        }
        for (com.fadcam.ui.faditor.model.Clip k : t.getOverlayClips()) {
            hear(k.getTranscripts(), k.getActiveTranscriptIndex(), k.getInPointMs(), k.getOutPointMs(), k.getSourceUri(), said, into);
        }
        for (com.fadcam.ui.faditor.model.AudioClip k : t.getAudioClips()) {
            hear(k.getTranscripts(), k.getActiveTranscriptIndex(), k.getInPointMs(), k.getOutPointMs(), k.getSourceUri(), said, into);
        }
        if (!said.isEmpty()) into.spoken = new Find.Words(android.text.TextUtils.join(" ", said));
    }

    private static void hear(@Nullable List<com.fadcam.ui.faditor.transcript.NamedTranscript> versions, int active, long inMs,
                             long outMs, @Nullable Uri source, @NonNull Set<String> said, @NonNull Facts into) {
        if (versions == null || versions.isEmpty()) return;
        com.fadcam.ui.faditor.transcript.Transcript tr =
                versions.get(active >= 0 && active < versions.size() ? active : 0).transcript;
        String used = join(tr.windowed(inMs, outMs));   // what was cut away is not in the project any more
        if (!used.isEmpty()) said.add(used);
        if (source == null || into.bySource.containsKey(source.toString())) return;
        String whole = join(tr);
        if (!whole.isEmpty()) into.bySource.put(source.toString(), new Find.Words(whole));
    }

    @NonNull
    private static String join(@NonNull com.fadcam.ui.faditor.transcript.Transcript tr) {
        StringBuilder b = new StringBuilder();
        for (com.fadcam.ui.faditor.transcript.TranscriptWord w : tr.words) b.append(b.length() > 0 ? " " : "").append(w.text);
        return b.toString();
    }

    /** A recording transcribed in a project is found by its words too: matched by its link, or by its file's name. */
    static void speakFor(@NonNull List<LibraryItem> items) {
        Map<String, Find.Words> byLink = new java.util.HashMap<>(), byFile = new java.util.HashMap<>();
        for (Facts f : KNOWN.values()) {
            for (Map.Entry<String, Find.Words> e : f.bySource.entrySet()) {
                byLink.put(e.getKey(), e.getValue());
                byFile.put(fileOf(e.getKey()), e.getValue());
            }
        }
        if (byLink.isEmpty()) return;
        for (LibraryItem it : items) {
            if (it.spoken != null || !it.isVideo() && !it.isAudio()) continue;
            Find.Words w = it.uri == null ? null : byLink.get(it.uri);
            if (w == null && it.fileName != null) w = byFile.get(it.fileName);
            it.spoken = w;
        }
    }

    /** The file's name at the end of a link of any kind ("…%2FRecordings%2Fx.mp4" is "x.mp4"). */
    @NonNull
    private static String fileOf(@NonNull String link) {
        String s = Uri.decode(link);
        return s.substring(Math.max(s.lastIndexOf('/'), s.lastIndexOf(':')) + 1);
    }

    private static void add(@NonNull Set<String> into, @Nullable Uri u) {
        if (u != null) into.add(u.toString());
    }

    /** A folder's files, all the way down; 0 when it is not there. */
    private static long sizeOf(@Nullable File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long n = 0L;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += sizeOf(k);
        return n;
    }

    /** One file's size by its link: a path's length, or what its provider says; -1 when gone or unknown. */
    private static long sizeOf(@NonNull Context c, @NonNull Uri u) {
        String scheme = u.getScheme();
        if (scheme == null || "file".equals(scheme)) {
            String path = u.getPath();
            File f = path == null ? null : new File(path);
            return f != null && f.isFile() ? f.length() : -1L;
        }
        if (!"content".equals(scheme)) return -1L;
        try (Cursor cur = c.getContentResolver().query(u, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (Exception ignored) {
            // a link whose permission lapsed or whose file is gone: not counted
        }
        return -1L;
    }
}
