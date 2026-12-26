package cc.joycreator.portal;

import android.Manifest;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * This phone's own small picture, so a computer can show which phone it is: the home wallpaper where a permission the
 * app already holds lets it be read, or a picture the owner chose. A JPEG of at most 64 KB in the screen's shape.
 */
final class PortalWallpaper {

    private static final int LIMIT = 65536;
    private static final int WIDE = 270;

    private PortalWallpaper() { }

    private static File chosen(Context c) {
        return new File(c.getNoBackupFilesDir(), "portal/own-picture.jpg");
    }

    /** Changes when the wallpaper or the chosen picture does. */
    static String mark(@NonNull Context c) {
        File own = chosen(c);
        if (own.exists()) return "chosen " + own.lastModified();
        if (Build.VERSION.SDK_INT < 24) return "wallpaper";
        return "wallpaper " + WallpaperManager.getInstance(c).getWallpaperId(WallpaperManager.FLAG_SYSTEM);
    }

    /** Any thread but the UI's. Empty when there is none to show. */
    @NonNull
    static byte[] jpeg(@NonNull Context c) {
        try {
            File own = chosen(c);
            if (own.exists()) {
                try (InputStream in = new FileInputStream(own)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    PortalFiles.copy(in, out, n -> { });
                    return out.toByteArray();
                }
            }
            byte[] found = small(c, wallpaper(c));
            return found == null ? new byte[0] : found;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w("Portal", "no picture of this phone: " + e.getClass().getSimpleName());
            return new byte[0];
        }
    }

    /** Null where it may not be read: no permission is asked for. A moving wallpaper has no still picture. */
    @Nullable
    private static Bitmap wallpaper(Context c) {
        if (Build.VERSION.SDK_INT >= 33 || c.checkPermission(Manifest.permission.READ_EXTERNAL_STORAGE,
                android.os.Process.myPid(), android.os.Process.myUid()) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        WallpaperManager walls = WallpaperManager.getInstance(c);
        if (walls.getWallpaperInfo() != null) return null;
        Drawable d = walls.getDrawable();
        if (d == null || d.getIntrinsicWidth() <= 0 || d.getIntrinsicHeight() <= 0) return null;
        float scale = Math.min(1f, 1600f / Math.max(d.getIntrinsicWidth(), d.getIntrinsicHeight()));
        Bitmap out = Bitmap.createBitmap(Math.max(1, (int) (d.getIntrinsicWidth() * scale)),
                Math.max(1, (int) (d.getIntrinsicHeight() * scale)), Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, out.getWidth(), out.getHeight());
        d.draw(new Canvas(out));
        return out;
    }

    @Nullable
    private static byte[] small(Context c, @Nullable Bitmap from) {
        if (from == null) return null;
        DisplayMetrics screen = new DisplayMetrics();
        ((DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY)
                .getRealMetrics(screen);
        int narrow = Math.min(screen.widthPixels, screen.heightPixels);
        int tall = Math.max(screen.widthPixels, screen.heightPixels);
        int[] cut = PortalCopyRules.crop(from.getWidth(), from.getHeight(), narrow, tall);
        Bitmap middle = Bitmap.createBitmap(from, cut[0], cut[1], cut[2], cut[3]);
        Bitmap little = Bitmap.createScaledBitmap(middle, WIDE, Math.max(1, (int) ((long) WIDE * tall / narrow)), true);
        for (int quality = 85; quality > 20; quality -= 15) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            little.compress(Bitmap.CompressFormat.JPEG, quality, out);
            if (out.size() <= LIMIT) return out.toByteArray();
        }
        return null;
    }

    /** Any thread but the UI's. False when that was not a picture. */
    static boolean choose(@NonNull Context c, @NonNull Uri uri) {
        try {
            BitmapFactory.Options look = new BitmapFactory.Options();
            look.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, look);
            }
            look.inJustDecodeBounds = false;
            look.inSampleSize = 1;
            while (Math.max(look.outWidth, look.outHeight) / look.inSampleSize > 2400) look.inSampleSize *= 2;
            byte[] jpeg;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                jpeg = small(c, BitmapFactory.decodeStream(in, null, look));
            }
            if (jpeg == null) return false;
            File own = chosen(c);
            File folder = own.getParentFile();
            if (folder != null && !folder.isDirectory() && !folder.mkdirs()) return false;
            try (OutputStream out = new FileOutputStream(own)) {
                out.write(jpeg);
            }
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w("Portal", "the chosen picture could not be read: " + e.getClass().getSimpleName());
            return false;
        }
    }

    static void forgetChosen(@NonNull Context c) {
        File own = chosen(c);
        if (own.exists() && !own.delete()) FLog.w("Portal", "the chosen picture stayed");
    }
}
