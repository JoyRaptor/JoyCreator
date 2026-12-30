package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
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
        say(room, asked.getAction());
    }

    /** For a page's own picker: asks with it, or says that the phone has none. False when it could not be asked. */
    public static <I> boolean ask(@NonNull Context page, @NonNull ActivityResultLauncher<I> picker, I what) {
        try {
            picker.launch(what);
            return true;
        } catch (ActivityNotFoundException e) {
            say(page, "a file picker");
            return false;
        }
    }

    private static void say(Context page, String asked) {
        FLog.w("NoFilePicker", "nothing on this phone opens " + asked);
        JoyToast.makeText(page, R.string.studio_no_file_picker, Toast.LENGTH_LONG).show();
    }
}