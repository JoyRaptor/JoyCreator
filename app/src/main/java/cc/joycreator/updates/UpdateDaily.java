package cc.joycreator.updates;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;

import com.fadcam.BuildConfig;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Settings › "Auto Update Check", off until it is turned on: when the app is opened, at most once a day, and each new version is told of once. Told in the
 * lobby only, never over a room or a take; About has it whenever it is looked for. The Play build leaves all this to Play.
 */
public final class UpdateDaily {

    private static final String LOOKED = "update_last_looked", TOLD = "update_last_told", SHEET = "UpdateAvailableBottomSheet";
    private static final long DAY = 24 * 60 * 60 * 1000L;

    /** Where the answer comes from; a test puts its own here. */
    @VisibleForTesting public static Function<String, UpdateAnswer> feed = Updates::check;

    private static UpdateAnswer known;
    private static boolean looking;

    private UpdateDaily() { }

    public static void opened(@NonNull FragmentActivity a, @NonNull BooleanSupplier lobby) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(a);
        if (BuildConfig.PLAY_BUILD || p.isShowOnboarding() || !SharedPreferencesManager.isAutoUpdateCheckEnabled(a)) return;
        if (lobby.getAsBoolean()) tell(a);
        long since = System.currentTimeMillis() - p.sharedPreferences.getLong(LOOKED, 0);
        if (looking || since >= 0 && since < DAY) return;
        looking = true;
        String mine = RunningVersion.of(a);
        new Thread(() -> {
            UpdateAnswer r = null;
            try {
                r = feed.apply(mine);
            } catch (RuntimeException e) {
                FLog.w("UpdateDaily", "no answer", e);
            }
            UpdateAnswer said = r;
            a.runOnUiThread(() -> {
                looking = false;
                if (said == null || said.failed) return;        // asked again when the app is next opened
                known = said;
                p.sharedPreferences.edit().putLong(LOOKED, System.currentTimeMillis()).apply();
                if (lobby.getAsBoolean()) tell(a);
            });
        }, "update-daily").start();
    }

    private static void tell(FragmentActivity a) {
        UpdateAnswer r = known;
        if (r == null || !r.hasStable || !a.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) return;
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(a);
        SharedPreferences s = p.sharedPreferences;
        if (r.stableVersion.equals(s.getString(TOLD, "")) || p.isRecordingInProgress() || p.isScreenRecordingInProgress()) return;
        if (a.getSupportFragmentManager().isStateSaved() || a.getSupportFragmentManager().findFragmentByTag(SHEET) != null) return;
        UpdateSheet.stable(r.stableVersion, r.stableUrl).show(a.getSupportFragmentManager(), SHEET);
        s.edit().putString(TOLD, r.stableVersion).apply();
    }
}
