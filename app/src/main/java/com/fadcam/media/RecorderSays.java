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

    /** @param with what goes into the words, if they have room for something */
    public static void warn(@NonNull Context c, int words, Object... with) { say(c, words, true, with); }

    public static void tell(@NonNull Context c, int words) { say(c, words, false); }

    private static void say(Context c, int words, boolean warn, Object... with) {
        Context app = c.getApplicationContext();
        String said = with.length == 0 ? app.getString(words) : app.getString(words, with);
        FLog.i("RecorderSays", app.getResources().getResourceEntryName(words));
        if (saidForTest.size() < 50) saidForTest.add(words);
        if (warn) notice(app, words, said);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                (with.length > 0 ? JoyToast.warn(app, said, JoyToast.LENGTH_LONG) : warn ? JoyToast.warn(app, words, JoyToast.LENGTH_LONG)
                        : JoyToast.makeText(app, words, JoyToast.LENGTH_LONG)).show();
            } catch (RuntimeException e) {
                FLog.w("RecorderSays", "could not be shown", e);
            }
        });
    }

    private static final String CHANNEL = "recorder_says";

    private static void notice(Context app, int words, String said) {
        try {
            android.app.NotificationManager m = (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (m == null) return;
            if (words == R.string.film_has_no_sound) m.cancel(CHANNEL, R.string.sound_has_gaps);      // it says more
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
