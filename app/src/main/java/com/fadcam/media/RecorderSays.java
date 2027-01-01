package com.fadcam.media;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What a recorder tells the person while it records or as it ends: the same words from every recorder. A warning also stays
 * as a silent notice with its time: during a lecture nobody looks at the phone.
 */
public final class RecorderSays {
    /** Tests only: what was said, oldest first. */
    public static final List<Integer> saidForTest = new CopyOnWriteArrayList<>();

    private RecorderSays() { }

    public static void warn(@NonNull Context c, int words) { say(c, words, true); }

    public static void tell(@NonNull Context c, int words) { say(c, words, false); }

    private static void say(Context c, int words, boolean warn) {
        Context app = c.getApplicationContext();
        FLog.i("RecorderSays", app.getResources().getResourceEntryName(words));
        if (saidForTest.size() < 50) saidForTest.add(words);
        if (warn) notice(app, words);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                (warn ? JoyToast.warn(app, words, JoyToast.LENGTH_LONG) : JoyToast.makeText(app, words, JoyToast.LENGTH_LONG)).show();
            } catch (RuntimeException e) {
                FLog.w("RecorderSays", "could not be shown", e);
            }
        });
    }

    /**
     * The second line of "Saved" when sound is missing (CAP-screensound); null when there is nothing to say of it. The log has all
     * there is to know. @param webcamToo the webcam's own film lost its sound, and that was said as it happened
     */
    @androidx.annotation.Nullable public static String missing(@NonNull Context c, @androidx.annotation.Nullable SoundTally of, boolean webcamToo) {
        int what = of == null ? SoundTally.NOTHING : of.what(), words;
        FLog.i("RecorderSays", "sound missing: " + (of == null ? "none was wanted" : of.missingMs() + " ms") + (webcamToo ? "; the webcam's film lost its sound partway" : ""));
        if (what == SoundTally.SECONDS) words = R.plurals.sound_missing_seconds;
        else if (what == SoundTally.MINUTES) words = R.plurals.sound_missing_minutes;
        else if (what == SoundTally.ALMOST_ALL) words = R.string.sound_almost_none;
        else if (webcamToo) words = R.string.webcam_sound_partway;
        else return null;
        if (saidForTest.size() < 50) saidForTest.add(words);
        boolean counted = what == SoundTally.SECONDS || what == SoundTally.MINUTES;
        return counted ? c.getResources().getQuantityString(words, of.number(), of.number()) : c.getString(words);
    }

    private static final String CHANNEL = "recorder_says";

    private static void notice(Context app, int words) {
        try {
            android.app.NotificationManager m = (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (m == null) return;
            // Somebody who gave the recorder's notification other words does not want this one to say "recording".
            com.fadcam.SharedPreferencesManager p = com.fadcam.SharedPreferencesManager.getInstance(app);
            if (!com.fadcam.SharedPreferencesManager.NOTIFICATION_PRESET_DEFAULT.equals(p.getNotificationPreset())) return;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                android.app.NotificationChannel c = new android.app.NotificationChannel(CHANNEL,
                        app.getString(R.string.recorder_says_channel), android.app.NotificationManager.IMPORTANCE_DEFAULT);
                c.setSound(null, null);         // it would be in the recording
                c.enableVibration(false);
                m.createNotificationChannel(c);
            }
            String said = app.getString(words);
            android.content.Intent open = new android.content.Intent(app, com.fadcam.MainActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
            m.notify(CHANNEL, words, new androidx.core.app.NotificationCompat.Builder(app, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification_icon)
                    .setContentTitle(app.getString(R.string.recorder_says_title))
                    .setContentText(said)
                    .setStyle(new androidx.core.app.NotificationCompat.BigTextStyle().bigText(said))
                    .setSilent(true).setShowWhen(true).setAutoCancel(true)
                    .setContentIntent(android.app.PendingIntent.getActivity(app, 0, open, android.app.PendingIntent.FLAG_IMMUTABLE))
                    .build());
        } catch (RuntimeException e) {
            FLog.w("RecorderSays", "no notice", e);
        }
    }

    /** The microphone's own words. */
    @NonNull public static MicReader.Tell microphone(@NonNull Context c) {
        return new MicReader.Tell() {
            @Override public void nothing(boolean switchedOff) { warn(c, switchedOff ? R.string.mic_switched_off : R.string.mic_gives_nothing); }
            @Override public void back() { tell(c, R.string.mic_is_back); }

            @Override public boolean allowed() {
                android.app.AppOpsManager ops = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
                if (ops == null) return true;
                int mode = ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_RECORD_AUDIO, android.os.Process.myUid(), c.getPackageName());
                return mode != android.app.AppOpsManager.MODE_IGNORED && mode != android.app.AppOpsManager.MODE_ERRORED;
            }
        };
    }
}
