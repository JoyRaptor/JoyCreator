package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.audio.AudioSink;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Timeline;

import java.lang.ref.WeakReference;

/**
 * "Preview in step": how the preview plays a project. The new way mixes all sounds into one output and lets the film run on
 * through its cuts; the way it was gives each piece of sound a player and an output of its own. Automatic takes the new one
 * where the other runs out of outputs. What is chosen holds until the preview stands still: never a change while it plays.
 */
public final class LiveLanesSetting {
    private static final String TAG = "PreviewInStep", PREFS = "studio_sound", MODE = "preview_in_step";
    public static final String AUTOMATIC = LaneWay.AUTOMATIC, ON = LaneWay.ON, OFF = LaneWay.OFF;
    private static volatile boolean now, refused, failed;
    @Nullable private static WeakReference<Timeline> of;

    private LiveLanesSetting() { }

    private static SharedPreferences sp(@NonNull Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    @NonNull public static String mode(@NonNull Context c) { return sp(c).getString(MODE, AUTOMATIC); }

    public static void setMode(@NonNull Context c, @NonNull String mode) { sp(c).edit().putString(MODE, mode).apply(); }

    /** Whether this project's preview plays the new way now. Main thread. */
    public static boolean oneMix(@NonNull Context c, @Nullable Timeline tl) {
        if (tl != null && (of == null || of.get() != tl)) {   // another project: what happened in the last one says nothing here
            of = new WeakReference<>(tl);
            refused = failed = false;
            choose(c, tl);
        }
        return now;
    }

    /** Looks again; only while nothing plays. True when it is the other way now, and the players have to be made anew. */
    public static boolean choose(@NonNull Context c, @NonNull Timeline tl) {
        boolean one = LaneWay.inStep(mode(c), tl.getAudioClips().size(), refused, failed);
        System.setProperty("joycreator.audio.clock.after.stalls", String.valueOf(one));   // read by the patched library, see below
        if (one == now) return false;
        now = one;
        FLog.i(TAG, (one ? "in step" : "as it was") + ": " + mode(c) + ", " + tl.getAudioClips().size() + " sounds" + (refused ? ", an output was refused" : "") + (failed ? ", the new way failed" : ""));
        return true;
    }

    /** Which of these get a player of their own, when each has one. */
    @NonNull
    public static boolean[] playersFor(@NonNull java.util.List<com.fadcam.ui.faditor.model.AudioClip> clips, long playheadMs) {
        long[][] at = new long[clips.size()][];
        for (int i = 0; i < at.length; i++) {
            com.fadcam.ui.faditor.model.AudioClip c = clips.get(i);
            at[i] = c == null ? new long[2] : new long[]{c.getOffsetMs(), c.getEndOnTimelineMs()};
        }
        return LaneWay.near(at, playheadMs);
    }

    // The library's clock: by itself it asks Android every ten seconds what is really heard and guesses in between; after a
    // stall of a tenth of a second the film's picture and the lanes were off by that for seconds (120 cuts, Note 9, 12-23).
    // Asking twice a second instead made it worse where the answers are noisy (2 GB emulator).

    /** The new way could not play this project: it goes back to the way it was at the next standstill. */
    public static void failed() { failed = true; }

    /** Hears when Android gives a player no output, or takes it away. */
    public static void watch(@NonNull ExoPlayer p) {
        p.addAnalyticsListener(new AnalyticsListener() {
            @Override public void onAudioSinkError(@NonNull EventTime t, @NonNull Exception e) {
                if (now || refused || !(e instanceof AudioSink.InitializationException || e instanceof AudioSink.WriteException)) return;
                FLog.w(TAG, "no output for a sound: " + e.getMessage());
                refused = true;
            }
        });
    }
}
