package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * For measuring only: four takes one after the other, the app left after each and come back to. It asks nothing that only a mended app
 * can do, so that the same lines run on today's app and on a mended one and their films can be laid side by side.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFourTakesTest extends StateWalkMoreHands {

    @Test public void fourTakes() throws Exception {
        cameraRoom();
        List<File> all = new ArrayList<>();
        try {
            for (int i = 1; i <= 4; i++) {
                hit(R.id.capture_record);
                until("filming, take " + i, 30_000, () -> clock() >= 6);
                Stop stop = stopByFinger();
                sleep(4000);
                homeAndBack(12_000);
                sleep(4000);
                File film = only();
                Log.i(TAG, "take " + i + ":");
                finished(film, stop);
                before.add(film);
                all.add(film);
            }
        } finally {
            before.removeAll(all);
        }
    }
}