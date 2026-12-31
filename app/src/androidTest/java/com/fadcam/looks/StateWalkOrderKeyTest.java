package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/** STATE walk: a red picture with a green middle, the green keyed out, under an effect layer and another over it (see {@link StateWalkPictureOrder}). */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOrderKeyTest {
    @Test public void aKeyedPictureUnderAndOverAnEffectLayer() throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-keyed.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(StateWalkMaskHand.RED);
        Paint green = new Paint();
        green.setColor(0xFF00FF00);
        new Canvas(b).drawRect(200, 110, 440, 250, green);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }

        StateWalkPictureOrder w = new StateWalkPictureOrder("key");
        int film = StateWalkPictureOrder.inverted(StateWalkMaskHand.BLUE);
        for (boolean over : new boolean[] {false, true}) {
            float x = over ? 0.75f : 0.25f;
            String name = over ? "over" : "under";
            TextOverlayItem p = StateWalkMaskHand.picture(w.project, name, StateWalkMaskHand.RED, x, 0.5f, 0.4f, over ? 9 : 3, 0, StateWalkPictureOrder.MS);
            p.setImageUri(Uri.fromFile(f).toString());
            p.getOrCreateCompositing().keyEnabled = true;
            w.shows("the hole of the one " + name, x, 0.5f, film);
            w.shows("the red of the one " + name, x - 0.16f, 0.5f,
                    over ? StateWalkMaskHand.RED : StateWalkPictureOrder.inverted(StateWalkMaskHand.RED));
        }
        w.shows("the film beside them", 0.5f, 0.1f, film);
        w.walk("key");
    }
}
