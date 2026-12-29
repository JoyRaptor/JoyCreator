package cc.joycreator.record;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.JoyToast;

/**
 * Our own work of the camera's service: it answers what the app asks of the service and keeps one take at a time
 * ({@link OneCameraTake}). The body that was there before stays the one in use until this one can do all it did.
 *
 * <p>Not here yet: the picture before a take, the other camera in the middle of a take, the takes Detect begins, and
 * a take that is sent to the Remote while it is filmed. Whoever asks for those is told so in the log, and nothing breaks.</p>
 */
public final class CameraSession implements CameraWork {
    private static final String TAG = "CameraSession";
    private static final String OURS = "camera_session_ours";

    private final Service service;
    private final TakeNotice notice;
    @Nullable private OneCameraTake take;
    private int lastId;

    /** No button leads here yet: only a test turns it on, until it can do all the old body does. */
    public static boolean chosen(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(OURS, false);
    }

    public static void choose(@NonNull Context c, boolean ours) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(OURS, ours).commit();
    }

    public CameraSession(@NonNull Service service) {
        this.service = service;
        notice = new TakeNotice(service);
    }

    @Override public int command(@Nullable Intent asked, int flags, int id) {
        lastId = id;
        String what = asked == null ? null : asked.getAction();
        OneCameraTake t = take;
        if (what == null) {
            idle(id);
        } else if (Constants.INTENT_ACTION_START_RECORDING.equals(what)) {
            start(asked);
        } else if (Constants.BROADCAST_ON_RECORDING_STATE_REQUEST.equals(what)) {
            Intent to = new Intent(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK).putExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, false);
            if (t != null) t.stands(to);
            else to.putExtra(Constants.INTENT_EXTRA_RECORDING_STATE, RecordingState.NONE);
            service.sendBroadcast(to.setPackage(service.getPackageName()));
            idle(id);
        } else if (t != null) {
            t.command(asked);
        } else {
            if (Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH.equals(what)) passing();   // asked as if a take were on
            FLog.i(TAG, "no take is on, so nothing is done about " + what);
            idle(id);
        }
        // After the app was ended in the middle of a take there is nothing to take up again: what was filmed is in its
        // file, and the next start of the app says so.
        return Service.START_NOT_STICKY;
    }

    private void start(@NonNull Intent asked) {
        OneCameraTake t = take;
        if (t != null && !t.leaving()) {
            JoyToast.warn(service, service.getString(R.string.recording_already_active), Toast.LENGTH_SHORT).show();
            return;
        }
        if (t != null) {        // the last one is still being put away
            passing();
            JoyToast.warn(service.getApplicationContext(), R.string.camera_resources_cooldown, Toast.LENGTH_LONG).show();
            service.sendBroadcast(new Intent(Constants.BROADCAST_ON_RECORDING_STOPPED)
                    .putExtra(Constants.EXTRA_RECORDING_SUCCESS, false).setPackage(service.getPackageName()));
            return;
        }
        take = new OneCameraTake(service, notice, this::done);
        take.begin(asked);
    }

    /** Android ends an app whose service was asked for with a notice and shows none. */
    private void passing() {
        if (take != null && !take.leaving()) return;      // its notice is up
        if (notice.begin()) notice.end();
    }

    private void idle(int id) {
        if (take == null) service.stopSelf(id);
    }

    private void done(@NonNull OneCameraTake t) {
        if (take != t) return;
        take = null;
        notice.end();
        service.stopSelf(lastId);
    }

    @Override public void over() {
        OneCameraTake t = take;
        take = null;
        if (t != null) t.over();
    }
}
