package com.fadcam.services;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.Nullable;

import cc.joycreator.record.CameraSession;
import cc.joycreator.record.CameraWork;

import com.fadcam.Constants;
import com.fadcam.media.OldRecorder;

/**
 * Films with one camera, also with the app away. This is the service Android knows, under the name every screen, widget and
 * shortcut starts; what it is asked for are the intents named in {@link com.fadcam.Constants}. The work itself is done by a
 * {@link CameraWork}: today the recorder that was there before ours ({@link OldCameraWork}), whose film, file and drawing
 * parts are ours unless the old recorder is ticked. Our own ({@link CameraSession}) is being built beside it.
 */
public class RecordingService extends Service {

    /** An idle picture asked for with this shows the whole stamp, its speed, compass, noise and weather too. */
    public static final String EXTRA_STAMP_SENSES = "STAMP_SENSES";
    /** The picture before a take shows all the camera sees, with the film in the middle of it. */
    public static final String EXTRA_SHOW_ALL = "SHOW_ALL";
    /** In "stopped", in the answer to "how do you stand" and in "complete": whether the last film is still being closed. */
    public static final String EXTRA_CLOSING = "CLOSING";
    /** With it: that film takes longer than a minute; the camera is free for the picture and photos, not yet for a take. */
    public static final String EXTRA_FILM_LEFT = "FILM_LEFT";
    /** With it: two minutes after Stop it is still not closed, and a new take may begin beside it. */
    public static final String EXTRA_FILM_LONG = "FILM_LONG";

    @Nullable private CameraWork work;

    @Override public void onCreate() {
        super.onCreate();
        OldRecorder.read(this);
        work = made();
    }

    /** Ours only where a test asks for it, and never with the old recorder ticked: it cannot do all the old body does yet. */
    private CameraWork made() {
        return !OldRecorder.camera() && CameraSession.chosen(this) ? new CameraSession(this) : new OldCameraWork(this);
    }

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        CameraWork w = work;
        if (w != null && asked != null && Constants.INTENT_ACTION_START_RECORDING.equals(asked.getAction()) && w.mayBeLeft()) {
            w.over();               // its film goes on being closed by itself
            work = w = made();
        }
        if (w != null) return w.command(asked, flags, id);
        stopSelf(id);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        CameraWork w = work;
        work = null;
        if (w != null) w.over();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}