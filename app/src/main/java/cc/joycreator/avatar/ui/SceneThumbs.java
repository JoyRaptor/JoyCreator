package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Each scene's own picture, as last kept (the pilot's {@code scene.thumb} at every save, kept beside its shelf entry, not in the
 * file): the room grabs the scene's picture off the glass when it saves, and the strip's scene cards, the Scenes sheet and the
 * scene's card in Set up show it. Kept in the app's cache by the scene's path, so the user's folder holds only the scene file;
 * a missing picture is drawn again at the next save.
 */
final class SceneThumbs {
    private SceneThumbs() {
    }

    /** The kept picture's width in px (the pilot's 160). */
    static final int W = 160;

    private static final android.util.LruCache<String, Bitmap> MEM = new android.util.LruCache<>(32);

    private static File fileOf(Context c, String path) {
        File dir = new File(c.getCacheDir(), "avatar-scene-pics");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, Integer.toHexString(path.hashCode()) + "-" + Integer.toHexString(path.length()) + ".webp");
    }

    /** The scene's picture, or null when none has been kept yet. Reads the cache file the first time (a few KB). */
    static Bitmap get(Context c, SceneStore.Entry e) {
        return get(c, e.path);
    }

    static Bitmap get(Context c, String path) {
        if (path == null) return null;
        Bitmap b = MEM.get(path);
        if (b != null) return b;
        File f = fileOf(c, path);
        if (!f.isFile()) return null;
        b = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (b != null) MEM.put(path, b);
        return b;
    }

    /** The scene's file was renamed: its picture goes with it. */
    static void moved(Context c, String from, String to) {
        Bitmap b = MEM.remove(from);
        if (b != null) MEM.put(to, b);
        File f = fileOf(c, from);
        if (f.isFile() && !f.renameTo(fileOf(c, to))) android.util.Log.w("AvatarRoom", "the scene's picture did not follow its new name");
    }

    /** Keep {@code full} (any size) as the picture of the scene at {@code path}; call off the main thread. */
    static void keep(Context c, String path, Bitmap full) {
        if (path == null || full == null || full.getWidth() < 2 || full.getHeight() < 2) return;
        int h = Math.max(1, Math.round(W * full.getHeight() / (float) full.getWidth()));
        Bitmap small = Bitmap.createScaledBitmap(full, W, h, true);
        MEM.put(path, small);
        try (FileOutputStream out = new FileOutputStream(fileOf(c, path))) {
            small.compress(Bitmap.CompressFormat.WEBP, 85, out);
        } catch (Exception ex) {
            android.util.Log.w("AvatarRoom", "the scene's picture was not kept", ex);
        }
    }
}
