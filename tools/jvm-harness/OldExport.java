package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * FadCam's, kept only to compare against: the old export's writing, as it stands in ForensicsExportCenterFragment
 * (writeExportZip, writeManifest, addSnapshotToZip, sanitize, escapeJson). There it needs a running page to open a picture; here
 * the pictures are handed in and the time is given, nothing else differs. Goes when the classic export page goes.
 */
final class OldExport {
    private OldExport() {}

    static void write(List<ForensicsSnapshotWithMedia> rows, MomentExport.Pictures pictures, OutputStream out, long now) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            StringBuilder builder = new StringBuilder();
            builder.append("{\"generated_at\":").append(now).append(",\"snapshots\":[");
            for (int i = 0; i < rows.size(); i++) {
                ForensicsSnapshotWithMedia row = rows.get(i);
                if (i > 0) builder.append(',');
                builder.append('{')
                        .append("\"snapshot_uid\":\"").append(escapeJson(row.snapshotUid)).append("\",")
                        .append("\"event_uid\":\"").append(escapeJson(row.eventUid)).append("\",")
                        .append("\"media_uid\":\"").append(escapeJson(row.mediaUid)).append("\",")
                        .append("\"event_type\":\"").append(escapeJson(row.eventType)).append("\",")
                        .append("\"class_name\":\"").append(escapeJson(row.className)).append("\",")
                        .append("\"confidence\":").append(String.format(Locale.US, "%.4f", row.confidence)).append(",")
                        .append("\"captured_epoch_ms\":").append(row.capturedEpochMs).append(',')
                        .append("\"timeline_ms\":").append(row.timelineMs).append(',')
                        .append("\"media_uri\":\"").append(escapeJson(row.mediaUri)).append("\",")
                        .append("\"media_missing\":").append(row.mediaMissing).append(',')
                        .append("\"sha256\":\"").append(escapeJson(row.sha256)).append("\"")
                        .append('}');
            }
            builder.append("]}");
            zos.putNextEntry(new ZipEntry("manifest.json"));
            zos.write(builder.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zos.closeEntry();
            for (ForensicsSnapshotWithMedia row : rows) {
                if (row.imageUri == null || row.imageUri.isEmpty()) continue;
                String ext = ".jpg";
                int dot = row.imageUri.lastIndexOf('.');
                if (dot > 0 && dot < row.imageUri.length() - 1) {
                    String candidate = row.imageUri.substring(dot).toLowerCase(Locale.US);
                    if (candidate.length() <= 5) ext = candidate;
                }
                String name = "snapshots/" + sanitize(row.snapshotUid) + ext;
                zos.putNextEntry(new ZipEntry(name));
                try (InputStream in = pictures.open(row.imageUri)) {
                    if (in != null) {
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = in.read(buffer)) > 0) zos.write(buffer, 0, read);
                    }
                } finally {
                    zos.closeEntry();
                }
            }
        }
    }

    private static String sanitize(String value) {
        if (value == null || value.isEmpty()) return "snapshot";
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}