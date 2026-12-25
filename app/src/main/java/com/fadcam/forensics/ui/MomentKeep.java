package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.documentfile.provider.DocumentFile;

import cc.joycreator.files.SaveFiles;

import com.fadcam.R;
import com.fadcam.FLog;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.ui.faditor.FaditorEditorActivity;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Detect's pictures out of Detect: into Downloads, into a folder the person chose, or into a new film in Studio. */
final class MomentKeep {
    private MomentKeep() {}

    /** Goes on when the screen is left, and says how far it is. */
    static void toDownloads(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> pictures, boolean move) {
        SaveFiles.Wanted all = new SaveFiles.Wanted();
        for (ForensicsSnapshotWithMedia r : pictures) all.add(Uri.parse(r.imageUri), name(r), 0, move);
        SaveFiles.save(c, all);
    }

    /** How many were copied, or -1 when the folder cannot be written. Slow: not on the main thread. */
    static int toFolder(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> pictures, @NonNull Uri folder) {
        DocumentFile to = DocumentFile.fromTreeUri(c, folder);
        if (to == null || !to.isDirectory() || !to.canWrite()) return -1;
        Set<String> taken = new HashSet<>();
        for (DocumentFile f : to.listFiles()) if (f.getName() != null) taken.add(f.getName().toLowerCase(Locale.US));
        int done = 0;
        for (ForensicsSnapshotWithMedia r : pictures) {
            String name = free(name(r), taken);
            DocumentFile f = to.createFile(name.toLowerCase(Locale.US).endsWith(".png") ? "image/png" : "image/jpeg", name);
            if (f == null) continue;
            boolean whole = false;
            try (InputStream in = c.getContentResolver().openInputStream(Uri.parse(r.imageUri));
                 OutputStream out = c.getContentResolver().openOutputStream(f.getUri(), "w")) {
                if (in != null && out != null) {
                    byte[] some = new byte[64 * 1024];
                    for (int n; (n = in.read(some)) > 0; ) out.write(some, 0, n);
                    out.flush();
                    whole = true;
                }
            } catch (Exception e) {
                FLog.w("MomentKeep", "one picture could not be copied", e);
                whole = false;
            }
            if (whole) done++; else f.delete();                  // no half pictures left in somebody's folder
        }
        return done;
    }

    /** {@code name}, or "name (2)" and so on when the folder has it; the answer counts as taken from now on. */
    static String free(String name, Set<String> taken) {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, end = dot > 0 ? name.substring(dot) : "", now = name;
        for (int i = 2; !taken.add(now.toLowerCase(Locale.US)); i++) now = stem + " (" + i + ")" + end;
        return now;
    }

    private static String name(ForensicsSnapshotWithMedia r) {
        String n = Uri.parse(r.imageUri).getLastPathSegment();
        return n == null || n.isEmpty() ? "detect_" + r.capturedEpochMs + ".jpg" : n.substring(n.lastIndexOf('/') + 1);
    }

    /** A film of these, in the order they were taken. */
    @NonNull static Intent studio(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> pictures) {
        List<ForensicsSnapshotWithMedia> inTime = new ArrayList<>(pictures);
        inTime.sort((a, b) -> Long.compare(a.capturedEpochMs, b.capturedEpochMs));
        ArrayList<Uri> all = new ArrayList<>();
        for (ForensicsSnapshotWithMedia r : inTime) all.add(Uri.parse(r.imageUri));
        return new Intent(c, FaditorEditorActivity.class).putParcelableArrayListExtra(FaditorEditorActivity.EXTRA_START_SHARED, all)
                .putExtra(FaditorEditorActivity.EXTRA_START_NAME, c.getString(R.string.forensic_intelligence_title));
    }
}
