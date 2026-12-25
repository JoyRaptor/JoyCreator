package cc.joycreator.ffmpegplan;

import android.os.SystemClock;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

/** P105: runs the bundled FFmpeg toolkit as the app does, saying each step first: on the emulator it may take the process down. */
final class Toolkit {
    private Toolkit() {}

    static String run(String what, String... args) {
        Film.say("toolkit " + what + ": starting");
        long t = SystemClock.elapsedRealtime();
        FFmpegSession s = FFmpegKit.executeWithArguments(args);
        String log = s.getAllLogsAsString();
        Film.say("toolkit " + what + ": " + s.getReturnCode() + " in " + (SystemClock.elapsedRealtime() - t) + " ms");
        if (!ReturnCode.isSuccess(s.getReturnCode())) {
            throw new AssertionError(what + " failed " + s.getReturnCode() + ": "
                    + (log == null ? "" : log.substring(Math.max(0, log.length() - 1500))));
        }
        return log == null ? "" : log;
    }
}