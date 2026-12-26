package cc.joycreator.portal;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * This phone's copy going into the omniclip. Android lets the clipboard be read only by the app in front, so
 * {@link #read} is for the UI thread of a focused window. The text is never logged or stored.
 */
final class PortalCopy {

    /** A picture bigger than this is not taken. */
    private static final long LIMIT = 40L * 1024 * 1024;

    static final class Found {
        final PortalCopyRules.Kind kind;
        final String text;
        final Uri uri;
        final long stamp;

        private Found(PortalCopyRules.Kind kind, String text, Uri uri, long stamp) {
            this.kind = kind;
            this.text = text;
            this.uri = uri;
            this.stamp = stamp;
        }

        static Found text(@NonNull String text) {
            return new Found(text.isEmpty() ? PortalCopyRules.Kind.EMPTY : PortalCopyRules.Kind.TEXT, text, null, 0);
        }

        boolean sendable() {
            return kind == PortalCopyRules.Kind.TEXT || kind == PortalCopyRules.Kind.PICTURE;
        }
    }

    private PortalCopy() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("portal_phone", Context.MODE_PRIVATE);
    }

    static boolean auto(Context c) {
        return prefs(c).getBoolean("autoCopy", true);
    }

    static void setAuto(Context c, boolean on) {
        prefs(c).edit().putBoolean("autoCopy", on).apply();
    }

    @NonNull
    static Found read(@NonNull Context c, boolean byItself) {
        try {
            ClipboardManager board = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipDescription about = board.getPrimaryClipDescription();
            if (about == null) return new Found(PortalCopyRules.Kind.EMPTY, null, null, 0);
            boolean secret = about.getExtras() != null && about.getExtras().getBoolean(PortalClip.SENSITIVE);
            CharSequence label = about.getLabel();
            String name = label == null ? null : label.toString();
            long stamp = Build.VERSION.SDK_INT >= 26 ? about.getTimestamp() : 0;
            long last = prefs(c).getLong("copied", 0);
            // Asked first, so that a clip Portal will not use is not even read.
            PortalCopyRules.Kind early = PortalCopyRules.sort(secret, name, false, true, stamp, last, byItself);
            if (early != PortalCopyRules.Kind.TEXT) return new Found(early, null, null, stamp);
            ClipData clip = board.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return new Found(PortalCopyRules.Kind.EMPTY, null, null, 0);
            ClipData.Item item = clip.getItemAt(0);
            // A clip may carry words and a picture, the picture not first: the picture is what is taken.
            Uri uri = null;
            for (int i = 0; i < clip.getItemCount() && uri == null; i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u == null || !"content".equals(u.getScheme())) continue;
                String type = c.getContentResolver().getType(u);
                if (type == null && clip.getItemCount() == 1 && about.hasMimeType("image/*")) type = "image/*";
                if (type != null && type.startsWith("image/")) uri = u;
            }
            boolean picture = uri != null;
            CharSequence words = picture ? null : item.getText() != null ? item.getText() : item.coerceToText(c);
            String text = words == null ? "" : words.toString();
            return new Found(PortalCopyRules.sort(false, name, picture, !text.isEmpty(), stamp, last, byItself),
                    text, picture ? uri : null, stamp);
        } catch (RuntimeException e) {
            FLog.w("Portal", "the clipboard could not be read: " + e.getClass().getSimpleName());
            return new Found(PortalCopyRules.Kind.EMPTY, null, null, 0);
        }
    }

    /**
     * Any thread but the UI's. A copied picture is first written to a file of our own, which the engine reads at once.
     * Null if that could not be done.
     */
    @Nullable
    static File picture(@NonNull Context c, @NonNull Found found) {
        File folder = new File(c.getCacheDir(), "portal-copy");
        if (!folder.isDirectory() && !folder.mkdirs()) return null;
        String type = c.getContentResolver().getType(found.uri);
        boolean asItIs = "image/png".equals(type) || "image/jpeg".equals(type);
        File out = new File(folder, UUID.randomUUID() + ("image/jpeg".equals(type) ? ".jpg" : ".png"));
        try (InputStream in = c.getContentResolver().openInputStream(found.uri);
             OutputStream to = new FileOutputStream(out)) {
            if (in == null) throw new IOException("nothing to read");
            if (asItIs) {
                final long[] size = {0};
                PortalFiles.copy(in, to, n -> {
                    size[0] += n;
                    if (size[0] > LIMIT) throw new IOException("too big");
                });
            } else {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                if (bitmap == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, to)) {
                    throw new IOException("not a picture");
                }
                if (out.length() > LIMIT) throw new IOException("too big");
            }
            return out;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            FLog.w("Portal", "a copied picture could not be read: " + e.getClass().getSimpleName());
            if (!out.delete()) FLog.w("Portal", "a temporary picture stayed");
            return null;
        }
    }

    /** Any thread but the UI's: hand it to the engine. The engine's answer, or null when a picture was unreadable. */
    @Nullable
    static String give(@NonNull Context c, @NonNull PortalEngine engine, @NonNull Found found) {
        File file = null;
        if (found.kind == PortalCopyRules.Kind.PICTURE) {
            file = picture(c, found);
            if (file == null) return null;
        }
        return give(c, engine, found, file);
    }

    /** As above, with the picture already taken into {@code file}, which is deleted here. */
    @Nullable
    static String give(@NonNull Context c, @NonNull PortalEngine engine, @NonNull Found found, @Nullable File file) {
        try {
            JSONObject args = new JSONObject().put("private", false);
            if (file != null) {
                args.put("picture", file.getAbsolutePath());
            } else {
                args.put("text", found.text);
            }
            String answer = engine.command(new JSONObject().put("cmd", "copied").put("args", args).toString());
            if (found.stamp != 0 && answer != null && new JSONObject(answer).optBoolean("ok")) {
                prefs(c).edit().putLong("copied", found.stamp).apply();
            }
            return answer;
        } catch (JSONException e) {
            return null;
        } finally {
            if (file != null && !file.delete()) FLog.w("Portal", "a temporary picture stayed");
        }
    }
}
