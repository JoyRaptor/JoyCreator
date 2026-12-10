package com.fadcam.streaming;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.SizeF;

import java.util.ArrayList;
import java.util.List;

/** Reads the phone's lenses for {@link RemoteLens}. Only the main lens of each side can be switched to today. */
final class RemoteLensReader {

    private RemoteLensReader() {}

    static List<RemoteLens> read(Context c) {
        List<RemoteLens> out = new ArrayList<>();
        boolean backMain = false, frontMain = false;
        try {
            CameraManager m = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            for (String id : m.getCameraIdList()) {
                CameraCharacteristics ch = m.getCameraCharacteristics(id);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                boolean front = facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
                float[] focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                SizeF size = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                String kind = RemoteLens.kind(front,
                        focal != null && focal.length > 0 ? focal[0] : 0f, size != null ? size.getWidth() : 0f);
                boolean first = front ? !frontMain : !backMain;
                if (front) frontMain = true; else backMain = true;
                out.add(new RemoteLens(id, front ? "front" : "back", kind, first));
            }
        } catch (Exception ignored) {
            // No camera access: an empty row, the page hides it.
        }
        return out;
    }
}
