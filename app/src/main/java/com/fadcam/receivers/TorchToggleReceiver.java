package com.fadcam.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import cc.joycreator.torch.Lamp;

/** {@code com.fadcam.TOGGLE_TORCH}: the torch on or out, without opening the app. */
public class TorchToggleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Lamp.of(context).toggle();
    }
}
