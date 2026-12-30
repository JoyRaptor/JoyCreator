package cc.joycreator.record;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

/**
 * The app's process has just been born, so nothing in it is filming. A note that says a take is going on was left by a
 * process that died in the middle of one (killed by the phone, or it fell over): the note is put right, so that the app
 * does not go on saying it films, the Library looks at its folders again and the next take can begin.
 *
 * <p>Every recorder lives in the app's main process; this must run there, before any of them wakes.</p>
 */
public final class AfterKill {
    private AfterKill() { }

    /** @return true when a take was found cut off */
    public static boolean onAppStart(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        boolean camera = p.isRecordingInProgress();
        boolean screen = p.isScreenRecordingInProgress() || !"NONE".equals(p.getScreenRecordingState());
        if (!camera && !screen) return false;
        FLog.w("AfterKill", "the app stopped in the middle of a take (camera " + camera + ", screen " + screen + ")");
        if (camera) {
            p.setRecordingInProgress(false);
            c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
                    .remove(Constants.PREF_RECORDING_START_TIME)
                    .remove(Constants.PREF_RECORDING_PAUSE_STARTED_AT)
                    .remove(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION)
                    .apply();
        }
        if (screen) {
            p.setScreenRecordingInProgress(false);
            p.setScreenRecordingState("NONE");
        }
        return true;
    }
}
