package com.fadcam.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * DEBUG BUILDS ONLY. Phone checks name their takes "TEST Camera ..." so they may delete them afterwards under
 * tools/phone-delete-guard.ps1 (the tablet and the Fold delete only TEST names). Switch off at the end of the check.
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.services.TakeNameProbe -e test on|off
 */
public class TakeNameProbe extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        boolean on = "on".equals(intent.getStringExtra("test"));
        context.getSharedPreferences("debug_checks", Context.MODE_PRIVATE).edit()
                .putBoolean("test_take_names", on).commit();
        setResultData(on ? "test take names on" : "test take names off");
    }
}
