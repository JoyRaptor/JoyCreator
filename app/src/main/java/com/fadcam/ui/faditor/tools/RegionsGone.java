package com.fadcam.ui.faditor.tools;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.model.FilmMarks;

import java.util.List;

/**
 * Says which regions went with the film an edit cut away (STU-regioncut). There is room for one message at a time, so it waits
 * for the edit's own ("Clip deleted") to go; where the ripple line offers "Leave them", that line says it instead
 * ({@link RippleAnswerLine}) and nothing comes over its button.
 */
public final class RegionsGone {
    private RegionsGone() {}

    private static final long LOOK_MS = 400L;

    public static void say(@NonNull Activity a, @NonNull FilmMarks marks) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (JoyBanner.showing() != null) {
                    new Handler(Looper.getMainLooper()).postDelayed(this, LOOK_MS);
                    return;
                }
                List<String> names = marks.takeGone();
                if (names.isEmpty()) return;               // said already, or back again
                JoyToast.done(a, words(a, names), JoyToast.LENGTH_LONG).show();
                android.util.Log.i("RegionsGone", "said: " + names.size());
            }
        });
    }

    @NonNull
    static String words(@NonNull Activity a, @NonNull List<String> names) {
        StringBuilder all = new StringBuilder();
        for (String n : names) {
            if (all.length() > 0) all.append(a.getString(R.string.studio_regions_gone_between));
            all.append(a.getString(R.string.studio_regions_gone_name, n));
        }
        return a.getResources().getQuantityString(R.plurals.studio_regions_gone, names.size(), names.size(), all.toString());
    }
}
