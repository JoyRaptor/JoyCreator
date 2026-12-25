package cc.joycreator.avatar.file;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.Callable;

/**
 * Sends a character as one file (P054) through Android's share sheet: packs it with {@link CharacterShare} (every picture inside),
 * writes it into the app's cache and hands it over. The file on the other phone opens through the room's Menu, Open.
 */
public final class CharacterSend {
    private static final String TAG = "AvatarRoom";

    private CharacterSend() {}

    /**
     * @param source the character's JSON; called on the folder thread, so it must not touch what the screen is changing
     * @param path   where the character lives in the folder (a character kept with its pictures beside the file reads them from
     *               there), or null when it has no file yet (its pictures are inside already)
     * @param fileName the name it travels under
     */
    public static void send(Activity a, Callable<JSONObject> source, String path, String fileName) {
        final Handler main = new Handler(Looper.getMainLooper());
        final String dir = path != null && path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
        JoyToast.makeText(a, a.getString(R.string.avatar_share_packing), Toast.LENGTH_SHORT).show();
        JoyFolderHome.io().execute(() -> {
            File out = null;
            try {
                JSONObject json = source.call();
                final JoyFolder jf = path == null ? null : JoyFolderHome.open(a);
                CharacterShare.Packed p = CharacterShare.pack(json, jf == null ? null : rel -> jf.readAll(Placement.join(dir, rel)));
                out = CharacterShare.put(new File(a.getCacheDir(), "avatar-share"), fileName, p.bytes(), System.currentTimeMillis(), FileOutputStream::new);
            } catch (Exception | OutOfMemoryError e) {              // (a character with very many pictures: said, not a crash)
                PhoneFull.note(a, e);
                Log.w(TAG, "character not packed for sharing", e);
                out = null;
            }
            final File f = out;
            main.post(() -> {
                if (a.isFinishing()) return;
                if (f == null) {
                    JoyToast.error(a, PhoneFull.was() ? R.string.avatar_share_full : R.string.avatar_share_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    Uri u = FileProvider.getUriForFile(a, a.getPackageName() + ".provider", f);
                    Intent send = new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, u)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    a.startActivity(Intent.createChooser(send, a.getString(R.string.avatar_share_title)));
                } catch (RuntimeException e) {
                    Log.w(TAG, "share sheet did not open", e);
                    JoyToast.error(a, R.string.avatar_share_failed, Toast.LENGTH_LONG).show();
                }
            });
        });
    }
}
