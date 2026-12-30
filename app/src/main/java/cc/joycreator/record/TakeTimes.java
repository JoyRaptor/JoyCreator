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
    private static final java.util.Map<String, Long> when = new java.util.HashMap<>();
    private static long began;
    private static String who = "?";

    /** Tests only: a take is this many milliseconds slower to say it films, so that its first picture is there before. */
    public static volatile int slowStartForTest;

    private TakeTimes() { }

    public static void slowStart() {
        int ms = slowStartForTest;
        if (ms > 0) SystemClock.sleep(ms);
    }

    /** A take begins; {@code who} names the recorder. */
    public static synchronized void begin(String recorder) {
        said.clear();
        when.clear();
        began = SystemClock.elapsedRealtime();
        who = recorder;
        FLog.i(TAG, "begin " + who + " at " + began);
    }

    /** Milliseconds from the take's beginning to that moment; -1 when it has not come. */
    public static synchronized long at(String what) {
        Long ms = when.get(what);
        return ms == null ? -1 : ms;
    }

    public static synchronized void mark(String what) {
        if (!said.add(what)) return;
        long now = SystemClock.elapsedRealtime();
        when.put(what, now - began);
        FLog.i(TAG, what + " " + who + " at " + now + ", " + (now - began) + " ms after the take began");
    }
}
