package cc.joycreator.avatar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.ClassicImport;
import cc.joycreator.avatar.file.FirstRunRule;

/**
 * The lobby's "make a new character" (its Character chip and the Avatar room's New). A person with no character yet gets the
 * room's first visit: Topps moving, the three ways to start and Joybot's walk-through ({@link FirstRunRule}); everyone else gets
 * a blank character, as the room's own Create new avatar. Found by avfirst.py (12-22): the chip opened an empty project list.
 */
public final class NewCharacterDoor {
    private NewCharacterDoor() {}

    public static void open(final Activity a) {
        final boolean shown = a.getSharedPreferences(FirstRunRule.PREFS, Context.MODE_PRIVATE).getBoolean(FirstRunRule.SHOWN, false);
        if (shown) {
            go(a, false);
            return;
        }
        final Context app = a.getApplicationContext();
        new Thread(() -> {                                  // (the folder is read: never on the main thread, nor behind its queue)
            int own;
            try {
                own = CharacterStore.list(app).size() + ClassicImport.notCopied(app).size();
            } catch (RuntimeException e) {
                Log.w("AvatarRoom", "new character: characters not counted", e);
                own = 0;
            }
            final boolean first = FirstRunRule.showDoor(true, false, false, own);
            a.runOnUiThread(() -> {
                if (!a.isFinishing() && !a.isDestroyed()) go(a, first);
            });
        }, "new-character-door").start();
    }

    private static void go(Activity a, boolean firstVisit) {
        Intent i = new Intent(a, AvatarRoomActivity.class);
        if (!firstVisit) i.putExtra(RoomDoor.EXTRA_NEW, "true");
        a.startActivity(i);
    }
}
