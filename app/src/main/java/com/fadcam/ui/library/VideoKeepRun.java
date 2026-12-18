package com.fadcam.ui.library;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.Placement;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * LIB-m1 / LIB-m2 (owner, 12-17): the Android half of {@link VideoKeep}. Saves a video's sound (M4A or MP3, with the
 * FFmpeg the app already carries) or the exact frame at a moment (full size, PNG or JPG) as a new file beside the
 * video in the Joy Creator folder, where the Library shows it at once. Used by the Library's long-press sheet, the
 * video player's buttons and Joybot. The answer comes back on the main thread; {@link #takeBack} is its Undo.
 */
public final class VideoKeepRun {
    private static final String TAG = "VideoKeep";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VideoKeepRun() {}

    /** What happened: the new file's path in the folder (null when nothing was saved) and the sentence to show. */
    public interface Done {
        void done(@Nullable String rel, @NonNull String message);
    }

    /** Folder thread or not: saves the sound of {@code uri} beside it. */
    public static void saveSound(@NonNull Context c, @NonNull String uri, @NonNull String videoName,
                                 @Nullable String folderPath, @NonNull VideoKeep.Sound kind, @NonNull Done done) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            String rel = null, said;
            File tmp = null;
            try {
                Uri u = Uri.parse(uri);
                String mime = audioMime(app, u);
                if (mime == null) {
                    post(done, null, app.getString(R.string.keep_sound_none));
                    return;
                }
                File dir = new File(app.getCacheDir(), "keep");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no cache folder");
                tmp = new File(dir, "sound-" + System.nanoTime() + "." + kind.ext);
                String in = "file".equals(u.getScheme()) ? u.getPath() : FFmpegKitConfig.getSafParameterForRead(app, u);
                String cmd = VideoKeep.soundCommand(in, tmp.getAbsolutePath(), kind, mime);
                FLog.i(TAG, "sound: " + kind + " from " + mime + (cmd.contains("-c:a copy") ? " (copied as it is)" : " (encoded)"));
                FFmpegSession s = FFmpegKit.execute(cmd);
                if (!ReturnCode.isSuccess(s.getReturnCode()) || !tmp.isFile() || tmp.length() == 0) {
                    throw new java.io.IOException("ffmpeg " + s.getReturnCode() + ": " + tail(s.getAllLogsAsString()));
                }
                try (InputStream fin = new FileInputStream(tmp)) {
                    rel = place(app, folderPath, VideoKeep.soundName(videoName, kind), fin);
                }
                said = rel == null ? app.getString(R.string.keep_no_folder)
                        : app.getString(R.string.keep_sound_saved, Placement.nameOf(rel));
                FLog.i(TAG, "sound saved: " + rel + " (" + tmp.length() / 1024 + " KB)");
            } catch (Exception | LinkageError e) {
                // LinkageError: FFmpeg's native library did not load (an x86 emulator, run 50226769871): say so, never crash
                FLog.w(TAG, "sound not saved: " + videoName, e);
                said = app.getString(R.string.keep_sound_failed);
                rel = null;
            } finally {
                if (tmp != null && tmp.exists() && !tmp.delete()) FLog.w(TAG, "temp sound left: " + tmp);
            }
            post(done, rel, said);
        }, "keep-sound").start();
    }

    /** Saves the exact frame at {@code positionMs} of {@code uri}, full size, beside it. */
    public static void saveFrame(@NonNull Context c, @NonNull String uri, @NonNull String videoName,
                                 @Nullable String folderPath, long positionMs, @NonNull VideoKeep.Picture kind,
                                 @NonNull Done done) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            String rel = null, said;
            Bitmap frame = null;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(app, Uri.parse(uri));
                frame = r.getFrameAtTime(Math.max(0, positionMs) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                if (frame == null) throw new java.io.IOException("no frame at " + positionMs + " ms");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                boolean ok = frame.compress(kind == VideoKeep.Picture.PNG ? Bitmap.CompressFormat.PNG
                        : Bitmap.CompressFormat.JPEG, 95, bytes);
                if (!ok) throw new java.io.IOException("not encoded");
                rel = place(app, folderPath, VideoKeep.frameName(videoName, positionMs, kind),
                        new ByteArrayInputStream(bytes.toByteArray()));
                said = rel == null ? app.getString(R.string.keep_no_folder)
                        : app.getString(R.string.keep_frame_saved, Placement.nameOf(rel));
                FLog.i(TAG, "frame saved: " + rel + " (" + frame.getWidth() + "x" + frame.getHeight() + ")");
            } catch (Exception | OutOfMemoryError e) {
                FLog.w(TAG, "frame not saved: " + videoName + " @ " + positionMs, e);
                said = app.getString(R.string.player_frame_failed);
                rel = null;
            } finally {
                if (frame != null) frame.recycle();
                try { r.release(); } catch (Exception ignored) { }
            }
            post(done, rel, said);
        }, "keep-frame").start();
    }

    /** Undo: the saved file goes to the folder's Trash (it can still come back from there). */
    public static void takeBack(@NonNull Context c, @NonNull String rel) {
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) { jf.trash(rel, System.currentTimeMillis()); jf.saveIndex(); }
                FLog.i(TAG, "taken back: " + rel);
            } catch (Exception e) {
                FLog.w(TAG, "not taken back: " + rel, e);
            }
        });
    }

    /** Beside the video when it is in the folder, else where exports go. Null when there is no folder. */
    @Nullable
    private static String place(@NonNull Context app, @Nullable String folderPath, @NonNull String name,
                                @NonNull InputStream in) throws Exception {
        final Object[] out = {null, null};
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    String dir = folderPath != null ? Placement.parentOf(folderPath)
                            : jf.prepareDir(Placement.What.EXPORT, null, null, null);
                    out[0] = jf.addFile(dir, name, in, "export");
                    jf.saveIndex();
                }
            } catch (Exception e) {
                out[1] = e;
            } finally {
                latch.countDown();
            }
        });
        latch.await();
        if (out[1] != null) throw (Exception) out[1];
        return (String) out[0];
    }

    /** The first sound track's mime, or null when the video has no sound. */
    @Nullable
    static String audioMime(@NonNull Context app, @NonNull Uri u) throws java.io.IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(app, u, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String m = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) return m;
            }
            return null;
        } finally {
            x.release();
        }
    }

    private static String tail(@Nullable String log) {
        if (log == null) return "";
        return log.length() > 400 ? log.substring(log.length() - 400) : log;
    }

    private static void post(@NonNull Done done, @Nullable String rel, @NonNull String said) {
        MAIN.post(() -> done.done(rel, said));
    }
}
