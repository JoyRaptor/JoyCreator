package cc.joycreator.rooms;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

/** A room's name held in the lobby: put it on the home screen. */
public final class RoomHold {
    private RoomHold() { }

    /** False when there is no icon for this room: the hold then does what it did before. */
    public static boolean menu(@NonNull Activity a, @Nullable String roomKey) {
        HomeRoom r = HomeRoom.ofKey(roomKey);
        if (r == null || !r.here(a)) return false;
        StudioDialog.builder(a).kind(DialogKind.MENU).setTitle(r.name)
                .setItems(new String[]{a.getString(R.string.home_page_put)}, (d, which) -> {
                    if (!RoomPin.ask(a, r)) JoyToast.warn(a, R.string.home_page_cannot, JoyToast.LENGTH_LONG).show();
                }).show();
        return true;
    }
}
