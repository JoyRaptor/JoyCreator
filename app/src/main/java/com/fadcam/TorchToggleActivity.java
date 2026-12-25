package com.fadcam;

import android.app.Activity;
import android.os.Bundle;

import cc.joycreator.light.Torch;

/** The home-screen button "Torch": the light on or off, and nothing on the screen. (Buttons on people's home screens hold this name.) */
public final class TorchToggleActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Torch.of(this).toggle();
        moveTaskToBack(true);
        finish();
    }
}
