package cc.joycreator.avatar.intake;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import android.util.Log;
import android.widget.Toast;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.UUID;

/**
 * AVA-k, the phone's half of "Edit in JoyBrush" ({@link PartReturnSwap} holds the logic): the part's drawing becomes a new JoyBrush
 * drawing that remembers where it came from, and the return door ({@link JoyBrushPartReturnActivity}) brings the painting back.
 */
public final class PartJoyBrush {
    private static final String TAG = "AvatarRoom";

    /** Test seam (androidTest only): when set, the intent that opens JoyBrush is handed here instead of being started. */
    public static volatile java.util.function.Consumer<Intent> onOpen;

    private PartJoyBrush() {}

    public static final PartReturnSwap.Codec CODEC = new PartReturnSwap.Codec() {
        @Override
        public String encode(byte[] bytes) {
            return Base64.encodeToString(bytes, Base64.NO_WRAP);
        }

        @Override
        public byte[] decode(String text) {
            return Base64.decode(text, Base64.DEFAULT);
        }
    };

    /**
     * Main thread. {@code png} is the part's own drawing (from {@link PartReturnSwap#outgoing}); the character is already saved at
     * {@code rel}. Makes the JoyBrush drawing on the folder thread, then opens it with the return asked for.
     */
    public static void send(final Activity from, final String rel, final String partId, final String img, final String name, final byte[] png) {
        final Context app = from.getApplicationContext();
        final String token = PartReturnSwap.token(rel, partId, img);
        final String noDrawing = from.getString(R.string.avatar_edit_jb_no_picture);
        JoyToast.makeText(from, R.string.avatar_edit_jb_working, Toast.LENGTH_SHORT).show();
        JoyFolderHome.io().execute(() -> {
            Intent open = null;
            String problem = null;
            File file = new File(app.getCacheDir(), "avatar-part-" + UUID.randomUUID() + ".png");
            try {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                    out.write(png);
                }
                open = cc.joycreator.joybrush.android.handoff.StudioReturn.drawingFromFrame(app, file, name, "");
                if (open == null) problem = noDrawing;
                else open.putExtra(PartReturnSwap.EXTRA_RECEIVER, PartReturnSwap.RECEIVER)
                        .putExtra(PartReturnSwap.EXTRA_TOKEN, token)
                        .putExtra(PartReturnSwap.EXTRA_LABEL, PartReturnSwap.LABEL);
            } catch (Exception e) {
                Log.w(TAG, "part not sent to JoyBrush", e);
                problem = e.getMessage();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            final Intent go = open;
            final String why = problem == null || problem.isEmpty() ? noDrawing : problem;
            from.runOnUiThread(() -> {
                if (from.isFinishing() || from.isDestroyed()) return;
                if (go != null) {
                    java.util.function.Consumer<Intent> hook = onOpen;
                    if (hook != null) hook.accept(go);                 // the emulator test reads the intent instead of leaving the room
                    else from.startActivity(go);
                } else JoyToast.error(from, from.getString(R.string.avatar_edit_jb_failed,
                        cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(why)), Toast.LENGTH_LONG).show();
            });
        });
    }

    /** The plain sentence for a refusal (0 for none). */
    public static int words(PartReturnSwap.Problem p) {
        switch (p) {
            case NO_PART: return R.string.avatar_back_no_part;
            case PART_CHANGED: return R.string.avatar_back_part_changed;
            case NO_OLD_PICTURE: return R.string.avatar_back_no_old;
            case UNREADABLE: return R.string.avatar_back_unreadable;
            case TOO_BIG: return R.string.avatar_back_too_big;
            case NO_ALPHA: return R.string.avatar_back_no_alpha;
            case BLANK: return R.string.avatar_back_blank;
            case SHAPE: return R.string.avatar_back_shape;
            default: return 0;
        }
    }

    /** A file directly in this app's cache, or null (anywhere else is never ours to read or delete). */
    public static File ownedCacheFile(Context c, String path) {
        if (path == null) return null;
        try {
            File f = new File(path).getCanonicalFile();
            File parent = f.getParentFile();
            return parent != null && parent.equals(c.getCacheDir().getCanonicalFile()) ? f : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Reads a cache file whole and deletes it (null when it is not ours or not readable). Folder thread. */
    public static byte[] takeCacheFile(Context c, String path) {
        File f = ownedCacheFile(c, path);
        if (f == null) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 48L * 1024 * 1024) return null;          // far past any part: not read
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "part picture not read", e);
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
