package cc.joycreator.portal;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.FLog;
import com.fadcam.R;

/** Asks Android for the screen. See-through: the owner sees only the system's own question, or nothing if he trusts the app. */
public final class PortalShowActivity extends Activity {

    private static final String CHANNEL = "portal_show_ask";
    private static final int ID = 7722;
    private static final int ASK = 1;
    private static final String TOLD = "hands_told";

    /** Main thread. In the background Android may not let the question open by itself: a notice leads to it. */
    static void ask(Context c) {
        Intent i = new Intent(c, PortalShowActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        NotificationManager n = PortalShow.notices(c);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            n.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.portal_show_ask_channel),
                    NotificationManager.IMPORTANCE_HIGH));
        }
        try {
            n.notify(ID, new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .setContentTitle(c.getString(R.string.portal_show_ask))
                    .setContentText(c.getString(R.string.portal_show_ask_more))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setTimeoutAfter(60_000)
                    .setContentIntent(PendingIntent.getActivity(c, 5, i, PendingIntent.FLAG_IMMUTABLE))
                    .build());
            c.startActivity(i);
        } catch (RuntimeException e) {
            FLog.w("Portal", "the question could not open by itself");
        }
    }

    /** Main thread: it was answered, or nobody waits for it now. */
    static void asked(Context c) {
        PortalShow.notices(c).cancel(ID);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        asked(this);
        if (state != null) return;
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        try {
            startActivityForResult(Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    ? m.createScreenCaptureIntent(
                            android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                    : m.createScreenCaptureIntent(), ASK);
        } catch (RuntimeException e) {
            FLog.w("Portal", "this phone cannot show its screen");
            PortalShow.of(this).no();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (request != ASK) return;
        if (result != RESULT_OK || data == null) {
            PortalShow.of(this).no();
            finish();
            return;
        }
        PortalShowService.begin(this, result, data);
        if (PortalHands.live() != null || getPreferences(MODE_PRIVATE).getBoolean(TOLD, false)) {
            finish();
            return;
        }
        // Said once. Later the way there is in the notice.
        getPreferences(MODE_PRIVATE).edit().putBoolean(TOLD, true).apply();
        AlertDialog told = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.portal_hands_title)
                .setMessage(R.string.portal_hands_why)
                .setPositiveButton(R.string.portal_hands_open, (d, w) -> startActivity(PortalShow.handsSettings()))
                .setNegativeButton(R.string.portal_hands_not, null)
                .setOnDismissListener(d -> finish())
                .show();
        com.fadcam.ui.faditor.util.HoverLabels.watch(told);
    }
}
