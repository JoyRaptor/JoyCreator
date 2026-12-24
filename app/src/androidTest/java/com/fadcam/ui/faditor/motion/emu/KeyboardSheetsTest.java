package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.dualcam.ui.DualCameraSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.miniapps.TorchToolFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * KBD-r2: the two number sheets no emulator script can walk to, because their rows ask for a lamp (Torch, Auto-off Timer, Custom)
 * or for two cameras at once (Both cameras, Edges, margin). The real screens and sheets, a real touch on the box, the real
 * keyboard: the box and the sheet's answers must stand above it.
 */
@RunWith(AndroidJUnit4.class)
public final class KeyboardSheetsTest {
    private final Context app = MotionEmu.ins().getTargetContext();
    private final StringBuilder said = new StringBuilder();
    private static final String[] PICKERS = {"com.android.documentsui", "com.google.android.documentsui"};
    private String hard;
    private MainActivity main;
    private int fails;

    @Before public void ready() throws Exception {
        android.content.SharedPreferences prefs = com.fadcam.SharedPreferencesManager.getInstance(app).sharedPreferences;
        if (!prefs.getBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, false))
            prefs.edit().putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        hard = sh("settings get secure show_ime_with_hard_keyboard").trim();
        sh("settings put secure show_ime_with_hard_keyboard 1");
        // A fresh phone is asked for its folder before anything else, unless it has no file picker: the emulator's is put away.
        if (emulator()) for (String p : PICKERS) sh("pm disable-user --user 0 " + p);
        main = (MainActivity) MotionEmu.ins().startActivitySync(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(6000);
        check(front(), "the app stands in front");
    }

    private static boolean emulator() { return android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"); }

    private boolean front() {
        AtomicReference<Boolean> yes = new AtomicReference<>(false);
        MotionEmu.ins().runOnMainSync(() -> yes.set(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).contains(main)));
        return yes.get();
    }

    @After public void tidy() throws Exception {
        MotionEmu.ins().runOnMainSync(main::finish);
        if (emulator()) for (String p : PICKERS) sh("pm enable " + p);
        if (hard.isEmpty() || "null".equals(hard)) sh("settings delete secure show_ime_with_hard_keyboard");
        else sh("settings put secure show_ime_with_hard_keyboard " + hard);
    }

    /** Row 71. */
    @Test public void theMarginBetweenTwoCameras() throws Exception {
        MotionEmu.ins().runOnMainSync(() -> OverlayNavUtil.show(main, new DualCameraSettingsFragment(), "DualCameraSettingsFragment"));
        SystemClock.sleep(2500);
        MotionEmu.ins().runOnMainSync(() -> main.findViewById(R.id.row_pip_margin).performClick());
        clear("dual-margin", app.getString(R.string.dual_cam_pip_margin_title));
        assertEquals(said.toString(), 0, fails);
    }

    /** Row 64. */
    @Test public void theTorchsOwnTime() throws Exception {
        TorchToolFragment torch = TorchToolFragment.newInstance();
        MotionEmu.ins().runOnMainSync(() -> OverlayNavUtil.show(main, torch, "torch_tool"));
        SystemClock.sleep(2500);
        Method ask = TorchToolFragment.class.getDeclaredMethod("showCustomTimerValueInput", String.class);
        ask.setAccessible(true);
        MotionEmu.ins().runOnMainSync(() -> {
            try { ask.invoke(torch, "seconds"); } catch (Exception e) { throw new IllegalStateException(e); }
        });
        clear("torch-time", app.getString(R.string.torch_timer_custom_title));
        assertEquals(said.toString(), 0, fails);
    }

    private void clear(String name, String title) throws Exception {
        SystemClock.sleep(2500);
        View sheet = sheet();
        check(sheet != null, name + ": the sheet is open");
        if (sheet == null) { shot(name + "-nothing"); return; }
        EditText box = find(sheet, EditText.class, null);
        check(box != null, name + ": it has a box");
        check(find(sheet, TextView.class, title) != null, name + ": it is \u201c" + title + "\u201d");
        if (box == null) return;
        Rect b = place(box);
        touch(b.centerX(), b.centerY());
        int bottom = main.getResources().getDisplayMetrics().heightPixels, keys = bottom;
        for (int i = 0; i < 20 && keys > bottom * 0.8; i++) { SystemClock.sleep(400); keys = keysTop(sheet); }
        SystemClock.sleep(1200);
        keys = keysTop(sheet);
        shot(name);
        check(keys < bottom * 0.8, name + ": the keyboard is up (its top " + keys + " of " + bottom + ")");
        b = place(box);
        check(above(b, keys), name + ": the box " + b + " stands above it");
        check(!above(b, b.centerY()), name + ": and the check would see one that does not");
        int answers = 0;
        for (int id : new int[]{android.R.string.ok, android.R.string.cancel, R.string.torch_timer_custom_apply}) {
            TextView t = find(sheet, TextView.class, app.getString(id));
            if (t == null) continue;
            answers++;
            check(above(place(t), keys), name + ": \u201c" + t.getText() + "\u201d " + place(t) + " stands above it");
        }
        check(answers > 0, name + ": it has an answer to press");
    }

    private static boolean above(Rect r, int keys) { return r.height() > 0 && r.bottom <= keys; }

    private static int keysTop(View sheet) {
        Rect r = new Rect();
        MotionEmu.ins().runOnMainSync(() -> sheet.getWindowVisibleDisplayFrame(r));
        return r.bottom;
    }

    /** The front sheet's window. */
    private View sheet() {
        AtomicReference<View> out = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> look(main.getSupportFragmentManager(), out));
        return out.get();
    }

    private static void look(FragmentManager m, AtomicReference<View> out) {
        for (Fragment f : m.getFragments()) {
            Dialog d = f instanceof DialogFragment ? ((DialogFragment) f).getDialog() : null;
            if (d != null && d.isShowing() && d.getWindow() != null) out.set(d.getWindow().getDecorView());
            if (f.getHost() != null) look(f.getChildFragmentManager(), out);
        }
    }

    private static <T extends TextView> T find(View root, Class<T> kind, String words) {
        AtomicReference<T> out = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> out.set(in(root, kind, words)));
        return out.get();
    }

    private static <T extends TextView> T in(View v, Class<T> kind, String words) {
        if (kind.isInstance(v) && v.isShown() && (words == null || words.equalsIgnoreCase(((TextView) v).getText().toString()))) return kind.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            T t = in(((ViewGroup) v).getChildAt(i), kind, words);
            if (t != null) return t;
        }
        return null;
    }

    private static Rect place(View v) {
        int[] l = new int[2];
        MotionEmu.ins().runOnMainSync(() -> v.getLocationOnScreen(l));
        return new Rect(l[0], l[1], l[0] + v.getWidth(), l[1] + v.getHeight());
    }

    private static void touch(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), i == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            MotionEmu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            if (i == 0) SystemClock.sleep(60);
        }
    }

    private void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        said.append(line).append('\n');
        MotionEmu.log(line);
        if (!ok) fails++;
    }

    private static void shot(String name) {
        try {
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("keyboard-sheets"), name + ".png"));
        } catch (Exception e) {
            MotionEmu.log("INFO  no picture: " + e);
        }
    }

    private static String sh(String command) throws Exception {
        StringBuilder b = new StringBuilder();
        try (ParcelFileDescriptor f = MotionEmu.ins().getUiAutomation().executeShellCommand(command);
             FileInputStream in = new FileInputStream(f.getFileDescriptor())) {
            for (int c; (c = in.read()) >= 0; ) b.append((char) c);
        }
        return b.toString();
    }
}
