package cc.joycreator.portal;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.os.Build;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Size;
import android.webkit.MimeTypeMap;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.fadcam.FLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What only Android can do for the file pages: say where this phone's storage is, make a small picture, open a file in
 * another app, tell the gallery. The engine calls it by name, on its own threads. Everything else about files (lists,
 * copying, the bin, which folders stay shut) is the engine's, the same as on the computer.
 */
@Keep
final class PortalOwnFiles {

    private static final long KEEP_MS = 3_000;

    private final Context app;
    private String[] volumes = {};
    private long asked;

    PortalOwnFiles(@NonNull Context app) {
        this.app = app.getApplicationContext();
    }

    /** Name, path, name, path. Empty while the owner has not allowed "All files access". */
    @Keep
    public synchronized String[] volumes() {
        if (!PortalFolders.allowed(app)) return new String[0];
        long now = SystemClock.elapsedRealtime();
        if (volumes.length > 0 && now - asked < KEEP_MS) return volumes;
        List<String> all = new ArrayList<>();
        StorageManager storage = (StorageManager) app.getSystemService(Context.STORAGE_SERVICE);
        // The app's own folder on each one that is mounted: the only way to them on every Android.
        for (File own : app.getExternalFilesDirs(null)) {
            File top = top(own);
            if (top == null || !top.canRead()) continue;
            StorageVolume volume = storage == null ? null : storage.getStorageVolume(top);
            String name = volume == null ? null : volume.getDescription(app);
            all.add(name == null || name.trim().isEmpty() ? top.getName() : name);
            all.add(top.getAbsolutePath());
        }
        volumes = all.toArray(new String[0]);
        asked = now;
        return volumes;
    }

    /** {@code /storage/1A2B-3C4D} of {@code /storage/1A2B-3C4D/Android/data/…}. */
    @Nullable
    static File top(@Nullable File own) {
        if (own == null) return null;
        String path = own.getPath();
        int cut = path.indexOf("/Android/");
        return cut <= 0 ? null : new File(path.substring(0, cut));
    }

    /** A JPEG no larger than this, or null: then the page shows the sign of its kind. */
    @Keep
    @Nullable
    public byte[] picture(String path, int side) {
        try {
            Bitmap small = small(new File(path), type(path), Math.max(16, Math.min(side, 2048)));
            if (small == null) return null;
            if (small.hasAlpha()) {
                Bitmap flat = Bitmap.createBitmap(small.getWidth(), small.getHeight(), Bitmap.Config.ARGB_8888);
                flat.eraseColor(0xFFF2F2F4);
                new Canvas(flat).drawBitmap(small, 0, 0, null);
                small.recycle();
                small = flat;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 85, out);
            small.recycle();
            return out.toByteArray();
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w("Portal", "no small picture: " + e.getClass().getSimpleName());
            return null;
        }
    }

    @Nullable
    private static Bitmap small(File file, String type, int side) throws IOException {
        boolean still = type.startsWith("image/"), film = type.startsWith("video/"), sound = type.startsWith("audio/");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Size size = new Size(side, side);
            if (still) return ThumbnailUtils.createImageThumbnail(file, size, null);
            if (film) return ThumbnailUtils.createVideoThumbnail(file, size, null);
            if (sound) return ThumbnailUtils.createAudioThumbnail(file, size, null);
            return null;
        }
        if (still) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample(Math.max(o.outWidth, o.outHeight), side);
            return BitmapFactory.decodeFile(file.getPath(), o);
        }
        if (!film && !sound) return null;
        MediaMetadataRetriever in = new MediaMetadataRetriever();
        try {
            in.setDataSource(file.getPath());
            if (film) return in.getFrameAtTime();
            byte[] cover = in.getEmbeddedPicture();
            return cover == null ? null : BitmapFactory.decodeByteArray(cover, 0, cover.length);
        } finally {
            in.release();
        }
    }

    /** The largest halving that still leaves at least {@code side}; the engine makes it exact. */
    static int sample(int longest, int side) {
        int n = 1;
        while (longest / (n * 2) >= side) n *= 2;
        return n;
    }

    /** False when no app here opens such a file. The engine has already refused what would run or install something. */
    @Keep
    public boolean open(String path) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(FileProvider.getUriForFile(app, app.getPackageName() + ".provider", new File(path)), type(path))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(view);
            return true;
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            FLog.w("Portal", "a file was not opened: " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** These came, went or changed: without this the gallery shows what is gone and misses what is new. */
    @Keep
    public void changed(String[] paths) {
        MediaScannerConnection.scanFile(app, paths, null, null);
    }

    @NonNull
    private static String type(String path) {
        int dot = path.lastIndexOf('.');
        String type = dot < 0 ? null
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substring(dot + 1).toLowerCase(Locale.ROOT));
        return type == null ? "*/*" : type;
    }
}
