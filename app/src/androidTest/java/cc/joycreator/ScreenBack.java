package cc.joycreator;

import android.content.ContentResolver;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.runner.Description;
import org.junit.runner.notification.RunListener;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Every instrumented run begins with this: on an emulator the screen's size, density and turning are put back if an earlier
 * class was ended before its own clean-up, and the log says so. On a real phone it reads and never writes. Named in
 * app/src/androidTest/AndroidManifest.xml; what to do is decided in {@link ScreenSize#atStart}.
 */
public final class ScreenBack extends RunListener {
    private static final String TAG = "AvatarEmu";

    @Override public void testRunStarted(Description all) {
        try {
            ContentResolver r = InstrumentationRegistry.getInstrumentation().getTargetContext().getContentResolver();
            boolean emulator = ScreenSize.emulator();
            Map<String, String> noted = new HashMap<>(), now = new HashMap<>();
            if (emulator) for (String what : ScreenSize.NOTED) noted.put(what, Settings.Global.getString(r, ScreenSize.note(what)));
            // read as an app may read them: no shell is opened where there is nothing to do
            now.put("size", set(read(() -> Settings.Global.getString(r, "display_size_forced"))));
            now.put("density", set(read(() -> Settings.Secure.getString(r, "display_density_forced"))));
            String held = read(() -> Settings.System.getString(r, Settings.System.ACCELEROMETER_ROTATION));
            String turn = read(() -> Settings.System.getString(r, Settings.System.USER_ROTATION));
            now.put("rotation", "0".equals(held) && turn != null && !turn.equals("0") ? "a held quarter turn, " + turn : null);
            ScreenSize.Start s = ScreenSize.atStart(emulator, noted, now);
            for (String w : s.say) Log.i(TAG, "SCREEN " + w);
            for (String c : s.run) shell(c);
            if (!s.run.isEmpty()) Thread.sleep(4000);   // the home screen and the bars are drawn anew
        } catch (Exception e) {
            // the tests go on: a wrong screen shows in them, and this line says why it was not put back
            Log.w(TAG, "SCREEN could not be looked at or put back", e);
        }
    }

    private interface Read { String get(); }

    /** An Android that does not let apps read one of them has the others still read. */
    private static String read(Read one) {
        try {
            return one.get();
        } catch (SecurityException e) {
            return null;
        }
    }

    private static String set(String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }

    private static void shell(String cmd) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(cmd))) {
            while (in.read() >= 0) { }
        }
    }
}
