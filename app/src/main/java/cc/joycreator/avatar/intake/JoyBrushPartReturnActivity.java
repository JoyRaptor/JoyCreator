package cc.joycreator.avatar.intake;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import cc.joycreator.avatar.AvatarRoom;
import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.RoomDoor;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;

/**
 * Internal receiver (AVA-k): JoyBrush's "Back to Avatar Studio" staged the painting of one part in
 * {@code <cache>/jb-board-export-<uuid>/} (as Send to Studio does). It is kept in the waiting folder
 * ({@link PartPaintDoor#waiting}) with the character and the part it belongs to, the stage is deleted, and the Avatar room
 * comes forward: the one underneath when it shows that character (its undo list kept), else opened on the character. The
 * room puts the painting in as one undo step ({@link PartPaintDoor#take}). A bad stage keeps nothing and says why.
 */
public final class JoyBrushPartReturnActivity extends Activity {
    private static final String TAG = "AvatarRoom";
    public static final String EXTRA_STAGE = "joybrush_board_bundle";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) { finish(); return; }   // the work was started before the screen was rebuilt
        final Intent i = getIntent();
        final String path = i.getStringExtra(EXTRA_STAGE);
        final String character = i.getStringExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_AVATAR_CHARACTER);
        final String item = i.getStringExtra(cc.joycreator.joybrush.android.handoff.StudioReturn.EXTRA_ITEM);
        JoyToast.makeText(this, R.string.avatar_part_return_opening, Toast.LENGTH_SHORT).show();
        new Thread(() -> receive(path, character, item), "avatar-part-receive").start();
    }

    private void receive(String path, String character, String item) {
        String problem = null;
        try {
            File png = PartPaintQueue.stagedPicture(getCacheDir(), path);
            if (png == null) throw new IllegalArgumentException("Incomplete board picture");
            if (character == null || character.trim().isEmpty()) throw new IllegalArgumentException("No character to go back to");
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(png.getPath(), bounds);
            if (bounds.outWidth < 1 || bounds.outHeight < 1) throw new IllegalArgumentException("The painting could not be read");
            String name = png.getName().substring(0, png.getName().length() - 4);
            PartPaintQueue.put(PartPaintDoor.waiting(this), character, item, name, png, System.currentTimeMillis());
        } catch (Exception e) {
            Log.w(TAG, "painting not received", e);
            problem = e.getMessage() == null ? "" : e.getMessage();
        } finally {
            if (PartPaintQueue.ownsStage(getCacheDir(), path)) deleteAll(new File(path));
        }
        final String why = problem;
        runOnUiThread(() -> {
            if (why == null && !isFinishing() && !isDestroyed()) {
                // the room that sent the part is underneath: bring it forward (JoyBrush closes) rather than open a second one;
                // when it shows another character (or none is open), the door opens this one (the other is saved first)
                Intent room = new Intent(this, AvatarRoomActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                if (!character.equals(AvatarRoom.openCharacterPath())) room.putExtra(RoomDoor.EXTRA_CHARACTER_PATH, character);
                startActivity(room);
            }
            finish();
            // after finish(): the banner lands on the screen underneath (JoyBrush), never on this closing one
            if (why != null) JoyToast.error(getApplicationContext(), getString(R.string.avatar_part_return_failed,
                    cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(why)), Toast.LENGTH_LONG).show();
        });
    }

    private static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        if (!f.delete()) Log.w(TAG, "stage not deleted: " + f.getName());
    }
}
