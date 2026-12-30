package com.fadcam.debug;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;

/**
 * A badly behaved app for the share-in checks: files with no name, no type or the wrong one, no size, nothing in them, and
 * a permission taken back before or during the copy (RoomDoorActivity room "share-awkward"; walk share_awkward). Debug only.
 */
public final class AwkwardFilesProvider extends ContentProvider {

    private static final byte[] MP4 = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0};
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

    @Override public boolean onCreate() { return true; }

    private static String which(Uri u) { return String.valueOf(u.getLastPathSegment()); }

    @Override public String getType(Uri u) {
        switch (which(u)) {
            case "wrongtype": return "image/jpeg";
            case "justafile": return "application/octet-stream";
            case "noname":    return null;
            default:          return which(u).startsWith("twice") ? "image/jpeg" : "video/mp4";
        }
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{p != null && p.length == 1 ? p[0] : OpenableColumns.DISPLAY_NAME});
        boolean size = p != null && p.length == 1 && OpenableColumns.SIZE.equals(p[0]);
        c.addRow(new Object[]{size ? sizeOf(which(u)) : nameOf(which(u))});
        return c;
    }

    private static Object nameOf(String w) {
        switch (w) {
            case "empty":     return "Empty film.mp4";
            case "wrongtype": return "Holiday";
            case "justafile": return "Dr. Smith talk";
            case "short":     return "Half film.mp4";
            case "refused":   return "Refused film.mp4";
            case "midway":    return "Taken back film.mp4";
            case "big":       return "Big film.mp4";
            case "huge":      return "Huge film.mp4";
            default:          return w.startsWith("twice") ? "Twice.jpg" : null;
        }
    }

    private static Object sizeOf(String w) {
        switch (w) {
            case "empty": return 0L;
            case "short": return 500_000L;
            case "huge":  return 3L << 40;
            default:      return null;
        }
    }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        final String w = which(u);
        if ("refused".equals(w)) throw new SecurityException("Permission Denial: the leave to read this has gone");
        final int bytes = "empty".equals(w) ? 0 : "short".equals(w) ? 100_000 : "big".equals(w) ? 60 << 20 : "midway".equals(w) ? 300_000 : 200_000;
        final byte[] head = w.startsWith("twice") ? JPG : MP4;
        final int seed = w.startsWith("twice") ? 7 : w.hashCode();
        try {
            final ParcelFileDescriptor[] ends = ParcelFileDescriptor.createReliablePipe();
            new Thread(() -> {
                ParcelFileDescriptor to = ends[1];
                try {
                    OutputStream out = new java.io.FileOutputStream(to.getFileDescriptor());
                    byte[] b = new byte[64 * 1024];
                    for (int i = 0; i < b.length; i++) b[i] = (byte) (i * 31 + seed);
                    for (int sent = 0; sent < bytes; ) {
                        byte[] part = b;
                        if (sent == 0) { part = b.clone(); System.arraycopy(head, 0, part, 0, head.length); }
                        int n = Math.min(part.length, bytes - sent);
                        out.write(part, 0, n);
                        sent += n;
                        if ("big".equals(w)) Thread.sleep(8);
                    }
                    if ("midway".equals(w)) to.closeWithError("permission taken back");
                    else to.close();
                } catch (IOException | InterruptedException e) {
                    try { to.close(); } catch (IOException ignored) { }   // the reader looked at the start and left
                }
            }, "awkward-" + w).start();
            return ends[0];
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
