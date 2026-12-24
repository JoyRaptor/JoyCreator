package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.fadcam.ui.faditor.StudioDialog;

/**
 * DEBUG ONLY. Puts a card of the kit over whatever room is up, so a check can photograph the same card over every room
 * (the pale strip at the bottom of the Note 9, 12-24):
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.dialogkit.CardOverReceiver</pre>
 * It changes nothing: the card has one button, and going back closes it.
 */
public final class CardOverReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        Activity a = JoyToast.screenUp();
        if (a == null || a.isFinishing() || a.isDestroyed()) {
            Log.i("CardOver", "no room is up");
            return;
        }
        StudioDialog.builder(a).kind(DialogKind.RESULT).setTitle("Test card")
                .setMessage("Look at the strip at the very bottom of the screen: it should be as dark as the room behind.")
                .setPositiveButton("Close", null).show();
        Log.i("CardOver", "card over " + a.getClass().getSimpleName());
    }
}
