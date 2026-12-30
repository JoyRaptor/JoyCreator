package cc.joycreator.rooms;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;

/** What a room's icon on the home screen opens: the room's picture for a moment, then the room itself, with no lobby. */
public final class RoomIconActivity extends Activity {
    private static final int FOLDER = 1;
    private static final String ASKED = "folder_asked";

    @Nullable private HomeRoom room;
    private boolean asked;

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        room = HomeRoom.of(getIntent());
        asked = state != null && state.getBoolean(ASKED);
        if (room != null) picture(room);
        if (!asked) go();                   // else the folder step is above this, and its answer comes
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(ASKED, asked);
    }

    private void picture(HomeRoom r) {
        FrameLayout ground = new FrameLayout(this);
        ground.setBackgroundColor(0xFF000000);
        ImageView v = new ImageView(this);
        v.setImageResource(r.icon);
        v.setContentDescription(getString(r.name));
        int size = SheetKit.dp(this, 96);
        ground.addView(v, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        setContentView(ground);
    }

    private void go() {
        if (room == null || !room.here(this)) {
            app();
            return;
        }
        if (RoomWatch.forward(room, this)) {
            close();
            return;
        }
        RoomWatch.forget(room, this);
        if (FirstSteps.takeOver(this, room)) {
            close();
            return;
        }
        Intent folder = JoyFolderSetupActivity.requiredIntent(this);
        if (folder != null) {
            asked = true;
            startActivityForResult(folder, FOLDER);
            return;
        }
        RoomEntry.open(this, room, this::close);
    }

    @Override protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (request != FOLDER) return;
        asked = false;
        if (JoyFolderSetupActivity.requiredIntent(this) != null) finish();      // no folder chosen: Back leaves, as it does in the app
        else go();
    }

    /** The room is not in this version: the app as its own icon opens it, and why. */
    private void app() {
        FLog.w("Rooms", "an icon for no room: " + getIntent().getData());
        JoyToast.warn(getApplicationContext(), R.string.room_icon_gone, JoyToast.LENGTH_LONG).show();
        Intent own = getPackageManager().getLaunchIntentForPackage(getPackageName());
        startActivity(own != null ? own : new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        close();
    }

    private void close() {
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
