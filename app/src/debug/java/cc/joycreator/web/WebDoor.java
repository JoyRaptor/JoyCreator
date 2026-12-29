package cc.joycreator.web;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * DEBUG BUILDS ONLY: where a test's own server is, one port on 127.0.0.1. Closed until a test in the app sets it, or a
 * script does (only adb holds the permission the receiver asks for), and closed again when the app is started afresh:
 * adb shell am broadcast -n com.fadcam.beta/cc.joycreator.web.WebDoor --ei port 8765
 */
public final class WebDoor extends BroadcastReceiver {

    public static volatile int standInPort = -1;

    static int standInPort() { return standInPort; }

    @Override
    public void onReceive(Context context, Intent intent) {
        standInPort = intent.getIntExtra("port", -1);
    }
}
