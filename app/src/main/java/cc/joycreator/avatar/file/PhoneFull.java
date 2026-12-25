package cc.joycreator.avatar.file;

import android.content.Context;
import android.os.StatFs;

import com.fadcam.joyfolder.SpaceErrors;

/** Why the last save that did not work did not: a phone with no room left is said as that, so the person knows what to do. */
public final class PhoneFull {
    private static final long GOOD_AS_FULL = 2L * 1024 * 1024;
    private static volatile boolean full;

    private PhoneFull() {
    }

    /** A save failed with this. Call where it is caught, on the folder thread. */
    public static void note(Context c, Throwable why) {
        boolean now = SpaceErrors.isOutOfSpace(why);
        try {
            now |= new StatFs(c.getFilesDir().getPath()).getAvailableBytes() < GOOD_AS_FULL;
        } catch (RuntimeException ignored) {
            // (the phone does not say: the reason itself has to)
        }
        full = now;
    }

    /** Whether the last save that failed did so because the phone is full. */
    public static boolean was() {
        return full;
    }
}
