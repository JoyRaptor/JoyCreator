package com.fadcam.dualcam.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.media.OldRecorder;

/**
 * Films with the front and the back camera at once, also with the app away. What it is asked for are the intents named
 * ..._DUAL_... in {@link Constants}, what it tells the broadcasts; the filming itself is {@link TwoCameraTake}, or the one
 * before it ({@link OldTwoCameraTake}) for somebody who wants that. It lives as long as a take does.
 */
public class DualCameraRecordingService extends Service {

    @Nullable private TwoTake take;
    @Nullable private Intent next;
    private int last;

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        last = id;
        boolean start = asked != null && Constants.INTENT_ACTION_START_DUAL_RECORDING.equals(asked.getAction());
        if (start && take != null && take.leaving()) {
            next = asked;       // the last take still finishes its file
        } else if (start || take != null && asked != null) {
            tell(asked);
        } else {
            stopSelf(id);
        }
        return START_NOT_STICKY;        // there is no take to go on with after the app was ended
    }

    private void tell(@NonNull Intent asked) {
        if (take == null) {
            OldRecorder.read(this);
            take = OldRecorder.camera() ? new OldTwoCameraTake(this) : new TwoCameraTake(this);
        }
        take.command(asked);
    }

    /** That take's file takes no more: when its film is put away, another take begins in its place. */
    void again(@NonNull TwoTake which) {
        if (which != take || next != null) return;
        next = new Intent(this, DualCameraRecordingService.class).setAction(Constants.INTENT_ACTION_START_DUAL_RECORDING);
    }

    /** That take is over and its film whole. */
    void done(@NonNull TwoTake which) {
        if (which != take) return;
        take = null;
        Intent again = next;
        next = null;
        if (again != null) tell(again);
        else stopSelf(last);
    }

    /** Tests only: as when Android takes a camera away. */
    private void cameraLost(boolean first) {
        if (take != null) take.cameraLost(first);
    }

    @Override public void onDestroy() {
        TwoTake t = take;
        take = null;
        if (t != null) t.over();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}
