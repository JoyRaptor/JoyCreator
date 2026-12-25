package com.fadcam.ui.livepage;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;

import java.util.Arrays;

/** The lamp the torch button lights, on a phone that has one at the back and one at the front ({@code TorchService} reads it). */
final class WhichLamp {

    private final SharedPreferences p;
    @Nullable private String back, front;

    WhichLamp(@NonNull Context c) {
        p = PreferenceManager.getDefaultSharedPreferences(c);
        CameraManager all = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        if (all == null) return;
        try {
            for (String id : all.getCameraIdList()) {
                CameraCharacteristics of = all.getCameraCharacteristics(id);
                if (!Boolean.TRUE.equals(of.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                Integer faces = of.get(CameraCharacteristics.LENS_FACING);
                if (faces == null) continue;
                if (faces == CameraCharacteristics.LENS_FACING_BACK && back == null) back = id;
                if (faces == CameraCharacteristics.LENS_FACING_FRONT && front == null) front = id;
            }
        } catch (CameraAccessException | RuntimeException ignored) { }      // no choice to offer, then
    }

    LivePage.Choice row(@NonNull Context c) {
        String[] words = {c.getString(R.string.torch_back), c.getString(R.string.torch_front), c.getString(R.string.torch_both)};
        return new LivePage.Choice("flashlight_on", c.getString(R.string.which_lamp), () -> words[now()],
                b -> b.chips(Arrays.asList(words), now(), this::set)).shown(() -> back != null && front != null);
    }

    private int now() {
        if (p.getBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, false)) return 2;
        return front != null && front.equals(p.getString(Constants.PREF_SELECTED_TORCH_SOURCE, null)) ? 1 : 0;
    }

    private void set(int which) {
        p.edit().putBoolean(Constants.PREF_BOTH_TORCHES_ENABLED, which == 2)
                .putString(Constants.PREF_SELECTED_TORCH_SOURCE, which == 2 ? null : which == 1 ? front : back).apply();
    }
}
