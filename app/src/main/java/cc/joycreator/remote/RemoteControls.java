package cc.joycreator.remote;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.fadcam.services.TorchService;
import com.fadcam.streaming.RecordAsk;
import com.fadcam.streaming.RemoteLensReader;
import com.fadcam.streaming.RemoteStreamManager;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.Lenses;
import com.fadcam.utils.ServiceStartPolicy;

import java.util.List;
import java.util.Locale;

/** What a signed-in browser may do with this phone, each through the same door the app's own buttons use. */
final class RemoteControls {

    /** The live view's loads: what the recorder is told while Remote is on. */
    private static final int LOW_BITS = 1_000_000, HIGH_BITS = 5_000_000, LOW_FPS = 15, HIGH_FPS = 30;

    private final Context c;
    private final RecordAsk ask = new RecordAsk();

    RemoteControls(Context c) {
        this.c = c;
    }

    private SharedPreferencesManager prefs() {
        return SharedPreferencesManager.getInstance(c);
    }

    private void recorder(String action) {
        ServiceStartPolicy.startRecordingAction(c, new Intent(c, RecordingService.class).setAction(action));
    }

    /** @param want "start", "stop", or null for a plain toggle. Two browsers pressing at once is one press. */
    String record(String want) {
        RecordAsk.Act act = ask.decide(want, prefs().isRecordingInProgress() || RecordingService.takeWaits(), RemoteStreamManager.getInstance().isPaused(),
                SystemClock.elapsedRealtime());
        if (act == RecordAsk.Act.START) recorder(Constants.INTENT_ACTION_START_RECORDING);
        if (act == RecordAsk.Act.STOP) recorder(Constants.INTENT_ACTION_STOP_RECORDING);
        if (act == RecordAsk.Act.RESUME) recorder(Constants.INTENT_ACTION_RESUME_RECORDING);
        return act.name().toLowerCase(Locale.US);
    }

    /** False when there is nothing to pause or go on with. */
    boolean pause(boolean pause) {
        boolean paused = RemoteStreamManager.getInstance().isPaused();
        if (paused == pause || (pause && !prefs().isRecordingInProgress())) return false;
        recorder(pause ? Constants.INTENT_ACTION_PAUSE_RECORDING : Constants.INTENT_ACTION_RESUME_RECORDING);
        return true;
    }

    /** The torch's own service hands it to the recorder when a take has the camera. */
    void torch() {
        c.startForegroundService(new Intent(c, TorchService.class).setAction(Constants.INTENT_ACTION_TOGGLE_TORCH));
    }

    /** @return null when it was done, else why not */
    String lens(@NonNull String id) {
        List<LensRule.Lens> row = RemoteLensReader.row(c);
        int i = LensRule.indexOf(row, id);
        if (i < 0) return "no-such-lens";
        LensRule.Lens lens = row.get(i);
        if (!Lenses.canSwitch(lens)) return "not-switchable";
        boolean take = prefs().isRecordingInProgress();
        if (take && !Lenses.switchableDuringTake(Lenses.current(c, row), lens)) return "not-during-a-take";
        Lenses.switchTo(c, lens, false, take);
        return null;
    }

    float zoom(double wanted) {
        SharedPreferencesManager p = prefs();
        CameraType cam = p.getCameraSelection();
        float ratio = (float) Math.max(0.5, Math.min(p.getMaxSupportedZoomRatio(cam), Double.isNaN(wanted) ? 1 : wanted));
        boolean whole = ratio <= 1f;                                // the whole picture: nothing to be off centre in
        p.setSpecificZoomRatio(cam, ratio);
        if (whole) p.setSpecificPan(cam, 0f, 0f);
        if (p.isRecordingInProgress()) {
            Intent i = new Intent(c, RecordingService.class).setAction(Constants.INTENT_ACTION_SET_ZOOM_RATIO)
                    .putExtra(Constants.EXTRA_ZOOM_RATIO, ratio);
            if (whole) i.putExtra(Constants.EXTRA_PAN_X, 0f).putExtra(Constants.EXTRA_PAN_Y, 0f);
            ServiceStartPolicy.startRecordingAction(c, i);
        }
        LocalBroadcastManager.getInstance(c).sendBroadcast(new Intent(Constants.BROADCAST_ON_ZOOM_CHANGED)
                .putExtra(Constants.EXTRA_BROADCAST_ZOOM_RATIO, ratio)
                .putExtra(Constants.EXTRA_BROADCAST_PAN_X, p.getSpecificPanX(cam))
                .putExtra(Constants.EXTRA_BROADCAST_PAN_Y, p.getSpecificPanY(cam)));
        return ratio;
    }

    /** From the next take on; {@link RemoteStreamManager} forgets it when Remote goes off. */
    boolean quality(String name) {
        boolean low = "LOW".equals(name);
        if (!low && !"HIGH".equals(name)) return false;
        c.getSharedPreferences("FadCamPrefs", Context.MODE_PRIVATE).edit()
                .putInt("stream_bitrate", low ? LOW_BITS : HIGH_BITS)
                .putInt("stream_fps_cap", low ? LOW_FPS : HIGH_FPS)
                .putString("quality_preset", name).apply();
        return true;
    }
}
