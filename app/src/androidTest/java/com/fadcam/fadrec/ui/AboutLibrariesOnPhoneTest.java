package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.about.AboutJoyFragment;

import org.junit.Test;
import org.junit.runner.RunWith;

/** About names FFmpeg and the libraries with it, and shows their licences. Which ones and which texts: AboutLibrariesTest on the PC. */
@RunWith(AndroidJUnit4.class)
public class AboutLibrariesOnPhoneTest extends CameraRoomCase {

    @Test public void ffmpegIsNamedAndItsLicencesCanBeRead() {
        room();
        main(() -> {
            AboutJoyFragment.open(activity());
            return null;
        });
        until("About", 8000, () -> shown(byId(R.id.aboutjoy_scroll)));
        sleep(1500);
        TextView words = saying(rig.app.getString(R.string.aboutjoy_ffmpeg));
        assertTrue("it is on the page", words != null);
        main(() -> {
            words.requestRectangleOnScreen(new android.graphics.Rect(0, 0, words.getWidth(), words.getHeight() + rig.h / 4), true);
            return null;
        });
        sleep(1200);
        rig.shot("about_ffmpeg");
        assertTrue("all its words can be read", HoverRig.whole(words) && words.getLayout().getEllipsisCount(words.getLineCount() - 1) == 0);
        long t = SystemClock.uptimeMillis();
        tap(saying(rig.app.getString(R.string.aboutjoy_ffmpeg_read)));
        until("the licences", 15_000, () -> shown(notice()));
        Log.i("AvatarEmu", "the licences showed after " + (SystemClock.uptimeMillis() - t) + " ms, the tap's own rests included");
        sleep(1200);
        rig.shot("about_ffmpeg_licences");
        TextView all = notice();
        assertTrue("to the last of them", all.getText().toString().contains("cpu_features: Apache License 2.0"));
        main(() -> ((ScrollView) all.getParent()).fullScroll(View.FOCUS_DOWN));
        sleep(1500);
        rig.shot("about_ffmpeg_licences_end");
    }

    private static TextView notice() {
        TextView v = find(s -> s.startsWith("FFmpeg in Joy Creator"));
        return v != null && v.getParent() instanceof ScrollView ? v : null;
    }

    private static TextView saying(String words) { return find(words::equals); }

    private static TextView find(java.util.function.Predicate<String> says) {
        return main(() -> {
            for (View w : HoverRig.windows()) {
                TextView v = find(w, says);
                if (v != null) return v;
            }
            return null;
        });
    }

    private static TextView find(View v, java.util.function.Predicate<String> says) {
        if (v instanceof TextView && says.test(((TextView) v).getText().toString())) return (TextView) v;
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            TextView t = find(((ViewGroup) v).getChildAt(i), says);
            if (t != null) return t;
        }
        return null;
    }
}
