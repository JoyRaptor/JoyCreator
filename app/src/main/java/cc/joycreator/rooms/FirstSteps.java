package cc.joycreator.rooms;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.utils.RuntimeCompat;

import cc.joycreator.intro.IntroScreen;
import cc.joycreator.updates.WhatsNewScreen;

/** What a person sees before anything else the first time, whichever door they came in by. */
public final class FirstSteps {
    private static final String EXTRA_ROOM = "first_steps_room";

    private FirstSteps() { }

    /**
     * Opens the first step that is due.
     *
     * @param room where to go afterwards; null for the lobby
     * @return true when one was due: the caller closes itself and opens nothing
     */
    public static boolean takeOver(@NonNull Activity from, @Nullable HomeRoom room) {
        SharedPreferencesManager manager = SharedPreferencesManager.getInstance(from);
        SharedPreferences prefs = manager.sharedPreferences;
        if (!prefs.getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false)) {
            // A new install, or the app's data was cleared.
            prefs.edit().putBoolean(Constants.COMPLETED_ONBOARDING_KEY, false)
                    .putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).commit();
        }
        if (!manager.isShowOnboarding()) return false;
        if (!prefs.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false)) {
            Activity open = RoomWatch.other(IntroScreen.class, from);
            if (open != null && (room != null || RoomWatch.inDoorTask(open))) {
                // It is already up behind another door: that one, not a second.
                open.getIntent().putExtra(EXTRA_ROOM, room == null ? null : room.id);
                RoomWatch.toFront(open);
                return true;
            }
            Intent intro = new Intent(from, IntroScreen.class);
            if (room != null) intro.putExtra(EXTRA_ROOM, room.id);
            from.startActivity(intro);
        } else if (!RuntimeCompat.isWatchDevice(from)) {
            from.startActivity(new Intent(from, WhatsNewScreen.class));
        }
        return true;
    }

    /** The room the person was on the way to when the first step came up; null for the lobby. */
    @Nullable public static HomeRoom room(@NonNull Activity step) {
        return HomeRoom.of(step.getIntent().getStringExtra(EXTRA_ROOM));
    }
}
