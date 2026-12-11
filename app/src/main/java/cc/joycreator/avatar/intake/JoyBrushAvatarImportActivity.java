package cc.joycreator.avatar.intake;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.widget.Toast;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.RoomDoor;
import cc.joycreator.avatar.file.CharacterStore;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;

/**
 * Internal receiver (W1-P026): a puppet board JoyBrush staged in {@code <cache>/jb-avatar-<uuid>/} becomes a character in
 * the Joy Creator folder, and the Avatar room opens on it. The stage is always deleted; a bad one saves nothing and says why.
 */
public final class JoyBrushAvatarImportActivity extends Activity {
    public static final String EXTRA_STAGE = "joybrush_avatar_stage";
    /** JoyBrush's AvatarExport.EXTRA_DRAWING: the drawing's file in its list, the character's way back (W1-P026). */
    public static final String EXTRA_DRAWING = "joybrush_avatar_drawing";
    private static final String TAG = "AvatarRoom";
    private static final String STAGE_PREFIX = "jb-avatar-";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) { finish(); return; }   // the work was started before the screen was rebuilt
        final String path = getIntent().getStringExtra(EXTRA_STAGE);
        JoyToast.makeText(this, R.string.jb_avatar_opening, Toast.LENGTH_SHORT).show();
        final String drawing = getIntent().getStringExtra(EXTRA_DRAWING);
        JoyFolderHome.io().execute(() -> receive(path, drawing));
    }

    /** On the folder thread: read, save, clean up, then open the room or say what went wrong. */
    private void receive(String path, String drawing) {
        File stage = ownedStage(path);
        int problem = 0;
        String saved = null;
        try {
            JoyBrushDoor.Result r = JoyBrushDoor.read(stage, b -> Base64.encodeToString(b, Base64.NO_WRAP));
            if (r.doc != null) JoyBrushDoor.markDrawing(r.doc.json, drawing);
            if (r.doc == null) problem = words(r.problem);
            else if ((saved = CharacterStore.save(this, r.doc, null)) == null) problem = R.string.jb_avatar_not_saved;
        } catch (RuntimeException e) {
            Log.w(TAG, "JoyBrush puppet not received", e);
            problem = R.string.jb_avatar_not_made;
        } finally {
            if (stage != null) deleteAll(stage);
        }
        final int bad = problem;
        final String rel = saved;
        runOnUiThread(() -> {
            if (bad == 0 && !isFinishing() && !isDestroyed())
                startActivity(new Intent(this, AvatarRoomActivity.class).putExtra(RoomDoor.EXTRA_CHARACTER_PATH, rel));
            finish();
            // after finish(): the banner lands on the screen underneath (JoyBrush), never on this closing one
            if (bad != 0) JoyToast.error(getApplicationContext(), bad, Toast.LENGTH_LONG).show();
        });
    }

    /** The stage only when it is ours to read and delete: a {@code jb-avatar-} folder directly in this app's cache. */
    private File ownedStage(String path) {
        if (path == null) return null;
        try {
            File stage = new File(path).getCanonicalFile();
            File parent = stage.getParentFile();
            return parent != null && parent.equals(getCacheDir().getCanonicalFile()) && stage.getName().startsWith(STAGE_PREFIX) ? stage : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static int words(JoyBrushDoor.Problem p) {
        switch (p) {
            case NO_STAGE: return R.string.jb_avatar_no_stage;
            case NO_ART: return R.string.jb_avatar_no_art;
            case NOT_PUPPET: return R.string.jb_avatar_not_puppet;
            case BAD_SIZE: return R.string.jb_avatar_bad_size;
            case BAD_DRAWING: return R.string.jb_avatar_bad_drawing;
            case BAD_SLOT: return R.string.jb_avatar_bad_slot;
            case SAME_SLOT: return R.string.jb_avatar_same_slot;
            default: return R.string.jb_avatar_not_made;
        }
    }

    private static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        if (!f.delete()) Log.w(TAG, "stage not deleted: " + f.getName());
    }
}
