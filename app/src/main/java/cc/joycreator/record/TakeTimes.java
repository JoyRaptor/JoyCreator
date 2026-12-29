package cc.joycreator.record;

import android.os.SystemClock;

import com.fadcam.FLog;

import java.util.HashSet;
import java.util.Set;

/**
 * When the first things of a take happened, in the log, each once for a take: the camera's session is ready, the camera
 * gave its first picture, the picture was drawn, the picture is in the file. It changes nothing; it is there to tell a
 * slow camera from a picture that was missed.
 */
public final class TakeTimes {
    private static final String TAG = "TakeTimes";
    private static final Set<String> said = new HashSet<>();
    private static long began;
    private static String who = "?";

    private TakeTimes() { }

    /** A take begins; {@code who} names the recorder. */
    public static synchronized void begin(String recorder) {
        said.clear();
        began = SystemClock.elapsedRealtime();
        who = recorder;
        FLog.i(TAG, "begin " + who + " at " + began);
    }

    public static synchronized void mark(String what) {
        if (!said.add(what)) return;
        long now = SystemClock.elapsedRealtime();
        FLog.i(TAG, what + " " + who + " at " + now + ", " + (now - began) + " ms after the take began");
    }
}
