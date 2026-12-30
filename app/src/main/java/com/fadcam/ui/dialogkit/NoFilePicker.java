package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;

/**
 * A phone whose Files app is switched off has nothing that answers when a room asks for a file, and Android throws
 * instead of opening a picker. A room that asks through {@code startActivityForResult} (its own, or a picker
 * registered with {@code registerForActivityResult}, which ends there too) says so here instead of stopping.
 */
public final class NoFilePicker {
    private NoFilePicker() {}

    /**
     * For a room's {@code startActivityForResult}: the ask failed with {@code e}. A plain {@code startActivity}
     * (no request code) is still the caller's to catch; anything asked for a result is told to the person.
     */
    public static void told(@NonNull Activity room, @NonNull Intent asked, int requestCode, @NonNull ActivityNotFoundException e) {
        if (requestCode < 0) throw e;
        FLog.w("NoFilePicker", "nothing on this phone opens " + asked.getAction());
        JoyToast.makeText(room, R.string.studio_no_file_picker, Toast.LENGTH_LONG).show();
    }
}