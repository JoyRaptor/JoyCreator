package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.markers.MarkerWorkspaceStore;
import com.fadcam.ui.faditor.project.BookmarkStore;

import java.io.File;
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

    /** What an undo has to bring back when there was no file yet: these times, no regions. */
    static void bare(@NonNull MarkerWorkspace.State s, @Nullable List<Long> times) {
        s.regions.clear();
        s.activeRegionId = null;
        s.loopEnabled = false;
        fit(s, times == null ? Collections.<Long>emptyList() : times);
    }
}
