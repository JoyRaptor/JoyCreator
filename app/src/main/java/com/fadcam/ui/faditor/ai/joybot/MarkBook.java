package com.fadcam.ui.faditor.ai.joybot;

import android.util.AtomicFile;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.markers.MarkerWorkspaceStore;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.FilmMarks;
import com.fadcam.ui.faditor.project.BookmarkStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * R-ST9: a project's markers and regions as the Studio shows them. Two files beside the project hold them: the markers' times
 * alone ({@link BookmarkStore}), and all of it with names and colours ({@link MarkerWorkspaceStore}). Whichever was written
 * last says when the markers are, as in the Studio.
 */
public final class MarkBook {
    private MarkBook() { }

    /** The file with names, colours and regions is there. */
    public static boolean kept(@NonNull File dir) { return MarkerWorkspaceStore.fileFor(dir).exists(); }

    @NonNull
    public static MarkerWorkspace.State load(@NonNull File dir) {
        List<Long> times = BookmarkStore.load(dir);
        MarkerWorkspace.State s = MarkerWorkspaceStore.load(dir, times);
        if (kept(dir) && BookmarkStore.fileFor(dir).lastModified() > MarkerWorkspaceStore.fileFor(dir).lastModified()) fit(s, times);
        return s;
    }

    /** False for marks a newer Joy Creator made: they are read, never written. */
    public static boolean canChange(@NonNull MarkerWorkspace.State s) { return MarkerWorkspaceStore.toSnapshotJson(s) != null; }

    @NonNull
    public static List<Long> times(@NonNull MarkerWorkspace.State s) {
        List<Long> out = new ArrayList<>();
        for (MarkerWorkspace.Point p : s.sortedPoints()) out.add(p.timeMs);
        return out;
    }

    /** Its markers stand at these times now; one that stood there keeps its name and colour. */
    public static void fit(@NonNull MarkerWorkspace.State s, @NonNull List<Long> times) {
        if (times(s).equals(times)) return;
        List<MarkerWorkspace.Point> left = new ArrayList<>(s.points), out = new ArrayList<>();
        for (long ms : times) {
            MarkerWorkspace.Point here = null;
            for (MarkerWorkspace.Point p : left) if (p.timeMs == ms) { here = p; break; }
            if (here != null) left.remove(here);
            out.add(here != null ? here : new MarkerWorkspace.Point("Bookmark " + (out.size() + 1), ms, 1));
        }
        s.points.clear();
        s.points.addAll(out);
    }

    /** Both files; the one with the names last, so that it counts. */
    public static boolean save(@NonNull File dir, @NonNull MarkerWorkspace.State s) {
        if (!canChange(s)) return false;
        BookmarkStore.save(dir, times(s));
        return MarkerWorkspaceStore.save(dir, s);
    }

    // ── STU-botmarks: marks that go with the film ────────────────────────────

    /** Before an edit: the project just loaded gets its marks, so that they go with the film as its layers do. Marks of a newer Joy Creator are never written, so they stay. */
    public static void handOver(@NonNull File dir, @NonNull FaditorProject project) {
        MarkerWorkspace.State s = load(dir);
        if (canChange(s)) project.getTimeline().marks().set(s);
    }

    /** Saves a project. */
    public interface Save { boolean run(); }

    /**
     * Saves the project with the marks its edits moved. The marks first: an open Studio reads them as it takes the project in. If
     * either is not saved, both files are put back as they were, and the answer is false.
     */
    public static boolean save(@NonNull File dir, @NonNull FaditorProject project, @NonNull Save save) {
        FilmMarks marks = project.getTimeline().marks();
        MarkerWorkspace.State now = marks.state();
        if (now == null || !marks.changed()) return save.run();
        File times = BookmarkStore.fileFor(dir), names = MarkerWorkspaceStore.fileFor(dir);
        boolean ok = false;
        byte[] a, b;
        try {
            a = bytes(times);
            b = bytes(names);
        } catch (IOException e) {
            FLog.w("MarkBook", "the marks could not be read before a save: " + e);
            return false;
        }
        try {
            ok = save(dir, now) && save.run();
        } finally {
            if (!ok) {
                putBack(times, a);
                putBack(names, b);
            }
        }
        if (ok) marks.set(now);
        return ok;
    }

    @Nullable
    private static byte[] bytes(File f) throws IOException {
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] some = new byte[8192];
            for (int n; (n = in.read(some)) > 0; ) out.write(some, 0, n);
            return out.toByteArray();
        }
    }

    private static void putBack(File f, @Nullable byte[] was) {
        AtomicFile file = new AtomicFile(f);
        if (was == null) {
            file.delete();
            return;
        }
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(was);
            file.finishWrite(out);
        } catch (IOException e) {
            if (out != null) file.failWrite(out);
            FLog.w("MarkBook", "the marks could not be put back: " + e);
        }
    }

    /** What an undo has to bring back when there was no file yet: these times, no regions. */
    static void bare(@NonNull MarkerWorkspace.State s, @Nullable List<Long> times) {
        s.regions.clear();
        s.activeRegionId = null;
        s.loopEnabled = false;
        fit(s, times == null ? Collections.<Long>emptyList() : times);
    }
}
