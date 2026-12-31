package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.BitmapFactory;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Set;

/**
 * STATE walk, a photo between takes: one before a take and one after it, with the same button. The take is as long as its clock,
 * both photos are in the Library under Photos and open, and the film plays.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPhotoTest extends StateWalkMoreHands {

    @Test public void onePhotoBeforeATakeAndOneAfter() throws Exception {
        Log.i(TAG, "SKIPPED: how sharp and how bright a photo is: the emulator's cameras are drawn");
        prefs.setCustomStorageUri(null);
        prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_INTERNAL);     // as on a phone where nobody chose otherwise
        countPhotos();
        cameraRoom();
        File one = photo(0);
        assertFalse("a photo is not a take", prefs.isRecordingInProgress());
        rig.shot(shot("after_photo"));
        until("the camera's picture stays", 20_000, CameraRoomCase::live);

        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 5);
        pauseAndGoOn();
        int at = clock();
        homeAndBack(6000);
        until("back from the home screen the clock has gone on", 10_000, () -> clock() >= at + 6);
        int clock = stopByFinger();
        File film = only();
        int length = finished(film, clock);
        assertEquals("the take left no photo of its own", 1, newPhotos().size());

        sleep(4000);
        until("the camera's picture after the take", 40_000, CameraRoomCase::live);
        File two = photo(1, one);

        library(R.string.library_kind_photos);
        look(one);
        look(two);
        chip(word(R.string.library_kind_recordings) + ": ");
        open(bare(film));
        plays(length, true);
    }

    private File photo(int had, File... known) {
        hit(R.id.capture_shot);
        until("one more photo", 25_000, () -> newPhotos().size() == had + 1);
        sleep(2000);
        Set<File> now = newPhotos();
        for (File f : known) now.remove(f);
        assertEquals("one touch, one photo", 1, now.size());
        File f = now.iterator().next();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        Log.i(TAG, f.getName() + ": " + o.outWidth + "x" + o.outHeight + ", " + f.length() + " bytes");
        assertTrue("it is a picture", o.outWidth > 200 && o.outHeight > 200);
        return f;
    }

    /** Its card, opened, and closed again with its own button. */
    private void look(File photo) {
        open(bare(photo));
        until("the photo opens", 15_000, () -> shown(byId(R.id.look_picture)));
        sleep(2500);
        rig.shot(shot("photo"));
        assertFalse("no trouble showing it", shown(byId(R.id.look_trouble)));
        tap(byId(R.id.look_close));
        until("the Library again", 10_000, () -> !shown(byId(R.id.look_picture)) && shown(byId(R.id.library_root)));
        sleep(1500);
    }
}
