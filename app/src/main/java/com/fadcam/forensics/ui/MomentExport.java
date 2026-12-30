package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Detect's pictures as one ZIP: {@code snapshots/} with every picture, and {@code manifest.json}, which says of each what was
 * seen, when, how sure that is and in which film. A picture that cannot be read is left out and said so in the list; it does not
 * stop the others. Plain Java.
 */
final class MomentExport {
    private MomentExport() {}

    interface Pictures {
        /** Null or an exception when it is not there. */
        InputStream open(String uri) throws IOException;
    }

    interface Step {
        /** So many of all are written; false to stop. */
        boolean at(int done);
    }

    static final class Stopped extends IOException {}

    /** How many pictures are in it. {@code out} is closed at the end. */
    static int write(List<ForensicsSnapshotWithMedia> rows, Pictures pictures, OutputStream out, long now, Step step) throws IOException {
        StringBuilder list = new StringBuilder("{\"generated_at\":").append(now).append(",\"snapshots\":[");
        Set<String> names = new HashSet<>();
        byte[] buffer = new byte[1 << 16];
        int in = 0, done = 0;
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(1);                                        // a JPEG does not get smaller; only the list does
            for (ForensicsSnapshotWithMedia row : rows) {
                String name = "";
                try (InputStream from = open(pictures, row.imageUri)) {
                    if (from != null) {
                        name = name(row, names);
                        zip.putNextEntry(new ZipEntry(name));
                        for (int n; (n = read(from, buffer)) > 0; ) zip.write(buffer, 0, n);
                        zip.closeEntry();
                        in++;
                    }
                }
                if (done > 0) list.append(',');
                line(list, row, name);
                if (!step.at(++done)) throw new Stopped();
            }
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(list.append("]}").toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return in;
    }

    private static InputStream open(Pictures pictures, String uri) {
        try {
            return uri == null || uri.isEmpty() ? null : pictures.open(uri);
        } catch (IOException | RuntimeException gone) {
            return null;
        }
    }

    /** A picture that breaks off half way is kept as far as it goes. What cannot be written is another matter and ends the export. */
    private static int read(InputStream from, byte[] buffer) {
        try {
            return from.read(buffer);
        } catch (IOException broken) {
            return -1;
        }
    }

    private static String name(ForensicsSnapshotWithMedia row, Set<String> taken) {
        String id = row.snapshotUid == null || row.snapshotUid.isEmpty() ? "snapshot" : row.snapshotUid.replaceAll("[^a-zA-Z0-9._-]", "_");
        String end = row.imageUri.substring(row.imageUri.lastIndexOf('.') + 1).toLowerCase(Locale.US);
        if (!end.matches("[a-z0-9]{1,4}")) end = "jpg";
        String name = "snapshots/" + id + "." + end;
        for (int n = 2; !taken.add(name); n++) name = "snapshots/" + id + "-" + n + "." + end;
        return name;
    }

    private static void line(StringBuilder to, ForensicsSnapshotWithMedia r, String file) {
        to.append('{');
        text(to, "snapshot_uid", r.snapshotUid);
        text(to, "event_uid", r.eventUid);
        text(to, "media_uid", r.mediaUid);
        text(to, "event_type", r.eventType);
        text(to, "class_name", r.className);
        to.append("\"confidence\":").append(String.format(Locale.US, "%.4f", Float.isNaN(r.confidence) ? 0f : r.confidence)).append(',');
        to.append("\"captured_epoch_ms\":").append(r.capturedEpochMs).append(',');
        to.append("\"timeline_ms\":").append(r.timelineMs).append(',');
        text(to, "media_uri", r.mediaUri);
        to.append("\"media_missing\":").append(r.mediaMissing).append(',');
        text(to, "sha256", r.sha256);
        text(to, "file", file);
        to.setCharAt(to.length() - 1, '}');
    }

    private static void text(StringBuilder to, String name, String value) {
        to.append('"').append(name).append("\":\"");
        for (char c : (value == null ? "" : value).toCharArray()) {
            if (c == '"' || c == '\\') to.append('\\').append(c);
            else if (c == '\n') to.append("\\n");
            else if (c == '\r') to.append("\\r");
            else if (c < ' ') to.append(String.format(Locale.US, "\\u%04x", (int) c));
            else to.append(c);
        }
        to.append("\",");
    }
}
