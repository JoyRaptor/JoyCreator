package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * The cards' pictures kept on the phone between visits (AVA-g1, owner 12-27: "no characters are showing"). A character's
 * card picture is drawn by reading the whole character, one at a time, about two seconds each; only sixteen were
 * remembered, and none after the app closed, so someone with many characters looked at empty cards on every visit. Each
 * picture is kept as a small PNG in the app's cache under its key (the file and when it last changed; a built-in one
 * with the app's own install time), so the next visit shows it at once and only a changed character is drawn again.
 * The system may empty the cache; then the pictures are drawn afresh.
 */
final class CardPictureFiles {
    private CardPictureFiles() {}

    /** How many pictures are kept; the oldest go first. */
    static final int KEEP = 96;

    private static File dir(Context c) {
        return new File(c.getApplicationContext().getCacheDir(), "avatar-cards");
    }

    private static long stamp = -1;

    private static File file(Context c, String key) {
        if (key == null || !(key.startsWith("file:") || key.startsWith("asset:"))) return null;     // characters only: a look's card is drawn each session
        try {
            if (stamp < 0) stamp = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
            byte[] h = MessageDigest.getInstance("SHA-1").digest((key + "|" + stamp).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 12; i++) s.append(String.format(java.util.Locale.US, "%02x", h[i]));
            return new File(dir(c), s + ".png");
        } catch (Exception e) {
            return null;
        }
    }

    /** The picture kept for this key, or null. Not on the main thread. */
    static Bitmap read(Context c, String key) {
        File f = file(c, key);
        if (f == null || !f.isFile()) return null;
        try {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) f.setLastModified(System.currentTimeMillis());     // (looked at: among the last to go)
            return b;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Keeps the picture for this key. Not on the main thread; a failure only means it is drawn again next time. */
    static void write(Context c, String key, Bitmap b) {
        File f = file(c, key);
        if (f == null || b == null) return;
        try {
            File d = dir(c);
            if (!d.isDirectory() && !d.mkdirs()) return;
            File tmp = new File(d, f.getName() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            if (!tmp.renameTo(f)) tmp.delete();
            File[] all = d.listFiles();
            if (all != null && all.length > KEEP) {
                java.util.Arrays.sort(all, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
                for (int i = 0; i < all.length - KEEP; i++) all[i].delete();
            }
        } catch (Exception e) {
            android.util.Log.w("AvatarRoom", "the card's picture was not kept", e);
        }
    }
}
