package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.player.edit.SpaceCheck;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/** A sound on its way into a project: how long it is, and an MP3 as one that can be cut to the moment ({@link ExactMp3}). */
public final class SoundIn {
    private static final String TAG = "SoundIn";

    private SoundIn() {}

    /** Its length; 0 when nobody can tell, and then it is not added: a guess cut a song to five seconds (12-25). */
    public static long lengthMs(@NonNull Context c, @NonNull Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, uri);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null && Long.parseLong(d) > 0) return Long.parseLong(d);
        } catch (Exception e) {
            FLog.w(TAG, "its length is not told", e);
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        return walked(c, uri);
    }

    /** A recording that was never finished says no length: read to its end. */
    private static long walked(Context c, Uri uri) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(c, uri, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                x.selectTrack(i);
                long last = 0;
                for (long t; (t = x.getSampleTime()) >= 0; x.advance()) last = Math.max(last, t);
                return last / 1000;
            }
        } catch (Exception e) {
            FLog.w(TAG, "it cannot be read", e);
        } finally {
            x.release();
        }
        return 0;
    }

    /** The exact copy in {@code dir} of an MP3 that needs one; null for any other sound, and when there is no room for it. */
    @Nullable
    public static Uri exact(@NonNull Context c, @NonNull Uri uri, @NonNull File dir) {
        File to = new File(dir, UUID.randomUUID() + ".m4a");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            return write(() -> open(c, uri), to) ? Uri.fromFile(to) : null;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "the MP3 stays as it is", e);
            return null;
        }
    }

    /** The same for a file that is the project's own already: the exact copy takes its place. */
    public static void makeExact(@NonNull File own) {
        File to = new File(own.getPath() + ".exact");
        try {
            if (write(() -> new java.io.FileInputStream(own), to) && !to.renameTo(own)) throw new IOException("not put in its place");
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "the MP3 stays as it is", e);
            //noinspection ResultOfMethodCallIgnored
            to.delete();
        }
    }

    private static boolean write(ExactMp3.Source from, File to) throws IOException {
        if (!ExactMp3.needed(from)) return false;
        long size = 0;
        try (InputStream in = from.open()) { size = in.available(); }
        if (SpaceCheck.tooFull(to.getParentFile().getUsableSpace() - size)) throw new IOException("no room");
        return ExactMp3.write(from, to) > 0;
    }

    @NonNull
    private static InputStream open(Context c, Uri uri) throws IOException {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new FileNotFoundException(uri.toString());
        return in;
    }
}
