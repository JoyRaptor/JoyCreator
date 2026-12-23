package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.MediaMetadataRetriever;
import android.util.Log;
import android.util.Size;
import android.view.TextureView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/** What the recorder really writes for each size and way up, beside the picture the room showed. A look, not a check. */
@RunWith(AndroidJUnit4.class)
public class FilmProbeTest extends CameraRoomCase {

    @Test public void look() throws Exception {
        CameraManager cm = (CameraManager) rig.app.getSystemService(Context.CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
            CameraCharacteristics c = cm.getCameraCharacteristics(id);
            Rect a = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            Size[] s = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(SurfaceTexture.class);
            Log.i("FilmProbe", "camera " + id + " facing " + c.get(CameraCharacteristics.LENS_FACING) + " turn "
                    + c.get(CameraCharacteristics.SENSOR_ORIENTATION) + " array " + a + " sizes " + Arrays.toString(s));
        }
        int n = 0;
        for (CameraType t : new CameraType[]{CameraType.BACK, CameraType.FRONT}) {
            for (int[] s : new int[][]{{1280, 720}, {640, 480}}) {
                for (String way : new String[]{SharedPreferencesManager.ORIENTATION_PORTRAIT, SharedPreferencesManager.ORIENTATION_LANDSCAPE}) {
                    one(++n, t, s, way);
                }
            }
        }
    }

    private void one(int n, CameraType t, int[] s, String way) throws Exception {
        prefs.sharedPreferences.edit().putInt(Constants.PREF_VIDEO_RESOLUTION_WIDTH, s[0])
                .putInt(Constants.PREF_VIDEO_RESOLUTION_HEIGHT, s[1])
                .putString(Constants.PREF_CAMERA_SELECTION, t.toString()).commit();
        prefs.setVideoOrientation(way);
        before = takes();
        room();
        until("live", 20_000, CameraRoomCase::live);
        sleep(1500);
        String name = "probe_" + n + "_" + t + "_" + s[0] + "x" + s[1] + "_" + way;
        save(name + "_shown", main(() -> ((TextureView) byId(R.id.capture_texture)).getBitmap()));
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(20_000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(4000);
        Log.i("FilmProbe", name + " pictures " + pictures());
        for (File f : fresh()) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(f.getAbsolutePath());
            Log.i("FilmProbe", name + " film " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) + "x"
                    + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) + " turn "
                    + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            save(name + "_saved", r.getFrameAtTime());
            r.release();
            f.delete();
        }
        sleep(2000);
    }

    private void save(String name, Bitmap b) throws Exception {
        if (b == null) return;
        File dir = new File(rig.app.getFilesDir(), "avatar-emu/hover");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
