package cc.joycreator.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

/** What the recorder's notification passes for, for whoever chose that it should. Null: it says what it is. */
public final class Disguise {

    private Disguise() { }

    @Nullable public static String title(@NonNull Context c, @NonNull String as, @Nullable String own) {
        return pick(c, as, own, R.string.notification_title_system_update, R.string.notification_title_downloading,
                R.string.notification_title_syncing, R.string.notification_title_custom_default);
    }

    /** Its line in the phone's own notification settings. */
    @Nullable public static String channel(@NonNull Context c, @NonNull String as, @Nullable String own) {
        return pick(c, as, own, R.string.notification_channel_system_updates, R.string.notification_channel_downloads,
                R.string.notification_channel_data_sync, R.string.notification_channel_generic);
    }

    @Nullable public static String text(@NonNull Context c, @NonNull String as, @Nullable String own, boolean paused) {
        return paused ? pick(c, as, own, R.string.notification_text_system_update_paused, R.string.notification_text_downloading_paused,
                R.string.notification_text_syncing_paused, R.string.notification_text_custom_default)
                : pick(c, as, own, R.string.notification_text_system_update_progress, R.string.notification_text_downloading_progress,
                R.string.notification_text_syncing_progress, R.string.notification_text_custom_default);
    }

    private static String pick(Context c, String as, String own, int update, int download, int sync, int noneOfTheirs) {
        switch (as) {
            case SharedPreferencesManager.NOTIFICATION_PRESET_SYSTEM_UPDATE: return c.getString(update);
            case SharedPreferencesManager.NOTIFICATION_PRESET_DOWNLOADING: return c.getString(download);
            case SharedPreferencesManager.NOTIFICATION_PRESET_SYNCING: return c.getString(sync);
            case SharedPreferencesManager.NOTIFICATION_PRESET_CUSTOM: return own != null && !own.isEmpty() ? own : c.getString(noneOfTheirs);
            default: return null;
        }
    }
}
