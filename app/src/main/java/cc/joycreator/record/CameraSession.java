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
 * ({@link OneCameraTake}) and, when none is on, the picture before one ({@link OneCameraLook}). The body that was there
 * before stays the one in use until this one can do all it did.
 *
 * <p>Not here yet: the takes Detect begins, and a take that is sent to the
 * Remote while it is filmed. Whoever asks for those is told so in the log, and nothing breaks.</p>
 */
public final class CameraSession implements CameraWork {
    private static final String TAG = "CameraSession";
    /** The saved choice; read and set by {@link #chosen} and {@link #choose}. */
    public static final String OURS = "camera_session_ours";

    private final Service service;
    private final TakeNotice notice;
    @Nullable private OneCameraTake take;
    @Nullable private OneCameraLook look;
    /** The page asked for its picture before it had a place to draw in. */
    private boolean lookWaits;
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
        } else if (Constants.INTENT_ACTION_START_PREVIEW_ONLY.equals(what)) {
            if (t == null) show(asked);
        } else if (Constants.INTENT_ACTION_STOP_PREVIEW_ONLY.equals(what)) {
            lookWaits = false;
            lookOver();
            idle(id);
        } else if (Constants.BROADCAST_ON_RECORDING_STATE_REQUEST.equals(what)) {
            Intent to = new Intent(Constants.BROADCAST_ON_RECORDING_STATE_CALLBACK).putExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, look != null);
            if (t != null) t.stands(to);
            else to.putExtra(Constants.INTENT_EXTRA_RECORDING_STATE, RecordingState.NONE);
            service.sendBroadcast(to.setPackage(service.getPackageName()));
            idle(id);
        } else if (t != null) {
            t.command(asked);
        } else if (look != null) {
            look.command(asked);
        } else if (lookWaits && Constants.INTENT_ACTION_CHANGE_SURFACE.equals(what)) {
            show(asked);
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
        lookWaits = false;
        lookOver();     // the camera is free before the take asks for it
        take = new OneCameraTake(service, notice, this::done);
        take.begin(asked);
    }

    /** The picture before a take, as soon as the page has a place to draw in. */
    private void show(@NonNull Intent asked) {
        android.view.Surface s = asked.getParcelableExtra("SURFACE");
        if (look != null) {
            look.command(asked);
            return;
        }
        if (s == null || !s.isValid()) {
            lookWaits = true;
            return;
        }
        lookWaits = false;
        look = new OneCameraLook(service);
        look.begin(asked);
        tellLook(true);
    }

    private void lookOver() {
        OneCameraLook l = look;
        look = null;
        if (l != null) l.over();
        tellLook(false);
    }

    private void tellLook(boolean on) {
        service.sendBroadcast(new Intent(on ? Constants.BROADCAST_ON_PREVIEW_ONLY_STARTED : Constants.BROADCAST_ON_PREVIEW_ONLY_STOPPED)
                .putExtra(Constants.EXTRA_PREVIEW_ONLY_ACTIVE, on).setPackage(service.getPackageName()));
    }

    /** Tells the pages how asking for the other camera went. @param why null when it went well */
    static void switched(@NonNull Context c, @Nullable com.fadcam.CameraType from, @Nullable com.fadcam.CameraType to, @Nullable String why) {
        Intent i;
        if (why == null && from != null && to != null) {
            i = new Intent(Constants.BROADCAST_ON_CAMERA_SWITCH_COMPLETE)
                    .putExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_FROM, from.toString())
                    .putExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_TO, to.toString());
        } else {
            i = new Intent(Constants.BROADCAST_ON_CAMERA_SWITCH_FAILED).putExtra(Constants.BROADCAST_EXTRA_SWITCH_ERROR_REASON, String.valueOf(why));
            if (to != null) i.putExtra(Constants.BROADCAST_EXTRA_CAMERA_TYPE_ATTEMPTED, to.toString());
        }
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(c).sendBroadcast(i);
    }

    /** Android ends an app whose service was asked for with a notice and shows none. */
    private void passing() {
        if (take != null && !take.leaving()) return;      // its notice is up
        if (notice.begin()) notice.end();
    }

    private void idle(int id) {
        if (take == null && look == null && !lookWaits) service.stopSelf(id);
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
        OneCameraLook l = look;
        look = null;
        if (l != null) l.over();
    }
}
