package cc.joycreator.rooms;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;

import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.shortcuts.ShortcutsManager;

/** A room's icon and the phone's home screen: asked for, and whether it is there. */
public final class RoomPin {
    private RoomPin() { }

    /** The phone's own question whether the icon may go on the home screen. False when this home screen takes none. */
    public static boolean ask(@NonNull Context c, @NonNull HomeRoom r) {
        ShortcutsManager phone = new ShortcutsManager(c);
        if (!phone.isPinSupported()) return false;
        HomeShortcut s = HomeShortcut.of(r);
        phone.requestPin(phone.buildShortcutForPin(s.id, s.intent(c), s.picture, c.getString(s.name)));
        return true;
    }

    /** On the home screen now, under its own name or one the person gave it. */
    public static boolean there(@NonNull Context c, @NonNull HomeRoom r) {
        String id = HomeShortcut.of(r).id + "_pin";
        for (ShortcutInfoCompat s : ShortcutManagerCompat.getShortcuts(c, ShortcutManagerCompat.FLAG_MATCH_PINNED)) {
            if (s.getId().startsWith(id)) return true;
        }
        return false;
    }
}
