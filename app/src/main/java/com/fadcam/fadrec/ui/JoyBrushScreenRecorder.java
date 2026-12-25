package com.fadcam.fadrec.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.annotation.NonNull;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.services.ScreenRecordingService;

import cc.joycreator.joybrush.android.JbScreenRecorder;

/**
 * EVD-i: JoyBrush's record row and recording pill drive Capture's own screen recorder: the same consent path Joybot
 * uses ({@link TransparentPermissionActivity} with {@code EXTRA_START_HERE}), the service's stop intent, and the state
 * and start time the service already keeps. Installed once at start-up.
 */
public final class JoyBrushScreenRecorder implements JbScreenRecorder.Host {

    private JoyBrushScreenRecorder() { }

    public static void install() { JbScreenRecorder.install(new JoyBrushScreenRecorder()); }

    /** The service's saved state word as JoyBrush's number. */
    static int stateOf(String word) {
        if ("PAUSED".equals(word)) return JbScreenRecorder.PAUSED;
        if ("IN_PROGRESS".equals(word)) return JbScreenRecorder.RECORDING;
        return JbScreenRecorder.IDLE;
    }

    private Context app;

    @Override
    public int state(@NonNull Context context) {
        app = context.getApplicationContext();
        int saved = stateOf(SharedPreferencesManager.getInstance(app).getScreenRecordingState());
        // A state left saved by a crash or an update says "recording" with no recorder running: nothing records.
        if (saved != JbScreenRecorder.IDLE && !com.fadcam.utils.ServiceUtils.isServiceRunning(app, ScreenRecordingService.class)) {
            return JbScreenRecorder.IDLE;
        }
        return saved;
    }

    @Override
    public long startedAt() {
        if (app == null) return 0L;
        return SharedPreferencesManager.getInstance(app).sharedPreferences.getLong("screen_recording_start_time", 0L);
    }

    @Override
    public void start(@NonNull Context context, boolean withSound) {
        app = context.getApplicationContext();
        Intent i = new Intent(context, TransparentPermissionActivity.class)
                .putExtra(TransparentPermissionActivity.EXTRA_START_HERE, true)
                .putExtra(Constants.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO, !withSound);
        if (!(context instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    @Override
    public void stop(@NonNull Context context) {
        context.startService(new Intent(context, ScreenRecordingService.class)
                .setAction(Constants.INTENT_ACTION_STOP_SCREEN_RECORDING));
    }

    @Override
    public void pause(@NonNull Context context) {
        context.startService(new Intent(context, ScreenRecordingService.class)
                .setAction(Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING));
    }

    @Override
    public void resume(@NonNull Context context) {
        context.startService(new Intent(context, ScreenRecordingService.class)
                .setAction(Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING));
    }

    @NonNull
    @Override
    public AutoCloseable watch(@NonNull Context context, @NonNull Runnable onChange) {
        app = context.getApplicationContext();
        LocalBroadcastManager lbm = LocalBroadcastManager.getInstance(app);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) { onChange.run(); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK);
        lbm.registerReceiver(r, f);
        return () -> lbm.unregisterReceiver(r);
    }
}
