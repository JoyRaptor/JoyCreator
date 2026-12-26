package cc.joycreator.portal;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.fadcam.FLog;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Runs only after the owner gave Android's notification access. It looks at messages (never ongoing or summary
 * notices), and passes on those of the apps the owner ticked, only while Portal is already running. It never starts
 * Portal, and never writes or logs what a message says. The same access lets {@link PortalPlaying} hear the players.
 */
public final class PortalTextsListener extends NotificationListenerService {

    private String lastSaid = "";

    /** Android binds this by itself, also after a restart: a chance to bring "Stay connected" back. */
    @Override
    public void onListenerConnected() {
        PortalStayService.begin(this);
        PortalPlaying.begin(this);
    }

    @Override
    public void onListenerDisconnected() {
        PortalPlaying.end();
    }

    @Override
    public void onDestroy() {
        PortalPlaying.end();
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_GROUP_SUMMARY)) != 0) return;
        Notification.Action reply = PortalTexts.replyAction(n);
        if (reply == null && !Notification.CATEGORY_MESSAGE.equals(n.category)) return;
        String pkg = sbn.getPackageName();
        String app = appName(n, pkg);
        PortalTexts.saw(this, pkg, app);
        if (!PortalTexts.chosen(this).contains(pkg)) return;
        CharSequence who = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (who == null || text == null) return;
        String said = sbn.getKey() + '\n' + who + '\n' + text;
        if (said.equals(lastSaid)) return;   // the same notice, put up again
        lastSaid = said;
        PortalEngine engine = PortalHub.of(this).engine;
        if (!(engine instanceof RustPortalEngine)) return;
        try {
            ((RustPortalEngine) engine).commandIfRunning(new JSONObject().put("cmd", "text_notice")
                    .put("args", new JSONObject().put("id", PortalTexts.keep(reply)).put("app", app)
                            .put("who", who.toString()).put("text", text.toString()).put("reply", reply != null))
                    .toString());
        } catch (JSONException e) {
            FLog.w("Portal", "a message could not be passed on");
        }
    }

    private String appName(Notification n, String pkg) {
        ApplicationInfo info = n.extras.getParcelable("android.appInfo");
        try {
            if (info == null) info = getPackageManager().getApplicationInfo(pkg, 0);
            return getPackageManager().getApplicationLabel(info).toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }
}
