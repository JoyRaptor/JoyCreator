package cc.joycreator.ffmpegplan;

import static org.junit.Assume.assumeFalse;

import android.os.Build;
import android.os.SystemClock;

import androidx.test.platform.app.InstrumentationRegistry;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

/** P105: runs the bundled FFmpeg toolkit as the app does, saying each step first. */
final class Toolkit {
    private Toolkit() {}

    /**
     * An emulator on a PC processor translates the ARM library, and dies on its first command (SIGILL in libndk_translation, all
     * four Toolkit classes, run 51753375640): skipped there. A phone runs it, and so does an emulator with a library of its own kind.
     */
    static void needsItsOwnProcessor() {
        String libs = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationInfo().nativeLibraryDir;
        assumeFalse("SKIPPED: our FFmpeg is an ARM library and does not run translated", libs.contains("arm") && Build.SUPPORTED_ABIS[0].startsWith("x86"));
    }

    static String run(String what, String... args) {
        needsItsOwnProcessor();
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