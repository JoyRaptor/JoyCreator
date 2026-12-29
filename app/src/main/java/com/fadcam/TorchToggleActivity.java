package com.fadcam;

import android.app.Activity;
import android.os.Bundle;

import androidx.annotation.Nullable;

import cc.joycreator.torch.Lamp;

/** The home screen's torch button: it can only start a screen, so this one switches the torch and is gone unseen. */
public class TorchToggleActivity extends Activity {
    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state == null) Lamp.of(this).toggle();
        moveTaskToBack(true);
        finish();
    }
}
