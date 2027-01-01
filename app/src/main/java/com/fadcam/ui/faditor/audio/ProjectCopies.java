package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The cleaned copies a project has, for {@link ClosedCopies}. */
public final class ProjectCopies {
    private ProjectCopies() {}

    /** The copies a project's clips play or keep for later, each with its film. */
    @NonNull
    public static Map<String, Uri> in(@NonNull Timeline t) {
        Map<String, Uri> all = new LinkedHashMap<>();
        List<Clip> films = new ArrayList<>(t.getClips());
        films.addAll(t.getOverlayClips());
        for (Clip c : films) for (String p : new String[]{c.getCleanSoundFile(), c.getParkedCleanSound()})
            if (p != null && c.getSourceUri() != null) all.put(p, c.getSourceUri());
        for (AudioClip c : t.getAudioClips()) {
            if (c.isBakedSource() && c.getBakedFromFile() != null && c.getBakedFromUri() != null) all.put(c.getBakedFromFile(), Uri.parse(c.getBakedFromUri()));
            if (c.getParkedBakeFile() != null && !c.isBakedSource()) all.put(c.getParkedBakeFile(), c.getSourceUri());
        }
        return all;
    }

    /** Every recording the clips come from. */
    @NonNull
    public static Set<Uri> films(@NonNull Timeline t) {
        Set<Uri> all = new HashSet<>(in(t).values());
        for (Clip c : t.getClips()) if (c.getSourceUri() != null) all.add(c.getSourceUri());
        for (Clip c : t.getOverlayClips()) if (c.getSourceUri() != null) all.add(c.getSourceUri());
        for (AudioClip c : t.getAudioClips()) if (c.getSourceUri() != null) all.add(c.getSourceUri());
        return all;
    }

    /** The same and, of these films, every other copy the project keeps: only an Undo step may still name it. */
    @NonNull
    @WorkerThread
    public static Map<String, Uri> withKept(@NonNull Map<String, Uri> named, @NonNull Set<Uri> films, @NonNull File projectDir) {
        Map<String, Uri> all = new LinkedHashMap<>(named);
        File[] kept = new File(projectDir, BakedAudioCache.BAKE_DIR).listFiles((d, n) -> n.endsWith(".m4a"));
        if (kept != null) for (File f : kept) for (Uri film : films)
            if (!all.containsKey(f.getPath()) && BakedAudioCache.isOf(f.getName(), film)) all.put(f.getPath(), film);
        return all;
    }

    /**
     * For an export, on a project object of its own: every copy it plays is mended first. One that cannot be is not played, as it would
     * run ahead: the film's own sound is, in time.
     *
     * @param begins run when a copy has to be mended
     * @return whether one was left out
     */
    @WorkerThread
    public static boolean beforeExport(@NonNull Context context, @NonNull Timeline t, @NonNull Runnable begins) {
        boolean left = false;
        for (Map.Entry<String, Uri> e : in(t).entrySet()) {
            ClosedCopies.End end = ClosedCopies.mend(context, e.getKey(), e.getValue(), begins);
            if (end != ClosedCopies.End.NO_ROOM && end != ClosedCopies.End.FAILED) continue;
            List<Clip> films = new ArrayList<>(t.getClips());
            films.addAll(t.getOverlayClips());
            for (Clip c : films) if (e.getKey().equals(c.getCleanSoundFile())) { c.setCleanSoundFile(null); left = true; }
            for (AudioClip c : t.getAudioClips()) if (c.isBakedSource() && e.getKey().equals(c.getBakedFromFile())) {
                c.setSourceUri(e.getValue());
                c.setBakedFrom(null, null);
                left = true;
            }
        }
        return left;
    }
}