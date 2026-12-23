package com.fadcam.media;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** What a recorder tells the person while it records or as it ends: the same words from every recorder. */
public final class RecorderSays {
    /** Tests only: what was said, oldest first. */
    public static final List<Integer> saidForTest = new CopyOnWriteArrayList<>();

    private RecorderSays() { }

    public static void warn(@NonNull Context c, int words) { say(c, words, true); }

    public static void tell(@NonNull Context c, int words) { say(c, words, false); }

    private static void say(Context c, int words, boolean warn) {
        Context app = c.getApplicationContext();
        FLog.i("RecorderSays", app.getResources().getResourceEntryName(words));
        if (saidForTest.size() < 50) saidForTest.add(words);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                (warn ? JoyToast.warn(app, words, JoyToast.LENGTH_LONG) : JoyToast.makeText(app, words, JoyToast.LENGTH_LONG)).show();
            } catch (RuntimeException e) {
                FLog.w("RecorderSays", "could not be shown", e);
            }
        });
    }

    /** The microphone's own words. */
    @NonNull public static MicReader.Tell microphone(@NonNull Context c) {
        return new MicReader.Tell() {
            @Override public void nothing(boolean switchedOff) { warn(c, switchedOff ? R.string.mic_switched_off : R.string.mic_gives_nothing); }
            @Override public void back() { tell(c, R.string.mic_is_back); }
        };
    }
}
