package com.fadcam.ui.livepage;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.BatterySettingsIntent;

/** "Let long takes run": Android asked not to put the app to sleep in the middle of one. Android itself holds the answer. */
public final class LongTakes {

    private LongTakes() { }

    public static LivePage.Choice row(@NonNull Context c) {
        return LivePage.Choice.tick("battery_saver", c.getString(R.string.long_takes_title), c.getString(R.string.long_takes_about),
                () -> allowed(c), on -> ask(c)).id(R.id.long_takes);
    }

    static boolean allowed(@NonNull Context c) {
        PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return p != null && p.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** Android's own question; to take it back, its own list. The page looks again when the person returns to it. */
    private static void ask(Context c) {
        Intent list = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        for (Intent i : new Intent[]{allowed(c) ? list : BatterySettingsIntent.forThisApp(c), list}) {
            try {
                c.startActivity(i);
                return;
            } catch (ActivityNotFoundException ignored) { }
        }
        JoyToast.error(c, R.string.long_takes_none, JoyToast.LENGTH_LONG).show();
    }
}
