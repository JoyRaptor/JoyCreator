package cc.joycreator.avatar.intake;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.RoomDoor;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.UUID;

/**
 * AVA-k: JoyBrush's "Back to Avatar" ends here. JoyBrush staged the painted page as a transparent PNG alone in
 * {@code <cache>/jb-part-return-<uuid>/part.png} ({@code joybrush_return_png}) and handed back our token unchanged
 * ({@code joybrush_return_token}: the character file, the part, the picture that went out). This door copies the PNG, deletes
 * JoyBrush's folder, and opens the room on that character with the picture to put in; the room checks it and swaps it in as ONE
 * undo step (an undo list lives in the room, so the room is the one that makes the step).
 */
public final class JoyBrushPartReturnActivity extends Activity {
    private static final String TAG = "AvatarRoom";
    private static final String STAGE_PREFIX = "jb-part-return-";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) { finish(); return; }   // the work was started before the screen was rebuilt
        final String png = getIntent().getStringExtra(PartReturnSwap.EXTRA_PNG);
        final String tokenText = getIntent().getStringExtra(PartReturnSwap.EXTRA_TOKEN);
        final PartReturnSwap.Token token = PartReturnSwap.parse(tokenText);
        if (token == null) {                       // not one of ours: clean up JoyBrush's folder and say so
            JoyFolderHome.io().execute(() -> { removeStage(png); });
            JoyToast.error(getApplicationContext(), R.string.avatar_back_nothing, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        JoyFolderHome.io().execute(() -> receive(png, tokenText, token));
    }

    /** On the folder thread: copy the PNG, delete JoyBrush's folder, then open the room. */
    private void receive(String png, String tokenText, PartReturnSwap.Token token) {
        File mine = null;
        try {
            File stage = ownedStage(png);
            if (stage != null) {
                File from = new File(stage, "part.png");
                if (from.isFile()) {
                    mine = new File(getCacheDir(), "avatar-part-back-" + UUID.randomUUID() + ".png");
                    try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(mine)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "part picture not copied", e);
            if (mine != null) { //noinspection ResultOfMethodCallIgnored
                mine.delete(); }
            mine = null;
        } finally {
            removeStage(png);
        }
        final String copy = mine == null ? null : mine.getAbsolutePath();
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                Intent open = new Intent(this, AvatarRoomActivity.class)
                        .putExtra(RoomDoor.EXTRA_CHARACTER_PATH, token.character)
                        .putExtra(PartReturnSwap.EXTRA_ROOM_TOKEN, tokenText)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                if (copy != null) open.putExtra(PartReturnSwap.EXTRA_ROOM_PNG, copy);
                startActivity(open);
            }
            finish();
        });
    }

    /** JoyBrush's folder only when it is ours to delete: a {@code jb-part-return-} folder directly in this app's cache. */
    private File ownedStage(String png) {
        if (png == null) return null;
        try {
            File stage = new File(png).getCanonicalFile().getParentFile();
            File parent = stage == null ? null : stage.getParentFile();
            return parent != null && parent.equals(getCacheDir().getCanonicalFile()) && stage.getName().startsWith(STAGE_PREFIX) ? stage : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void removeStage(String png) {
        File stage = ownedStage(png);
        if (stage != null) deleteAll(stage);
    }

    private static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        if (!f.delete()) Log.w(TAG, "stage not deleted: " + f.getName());
    }
}
