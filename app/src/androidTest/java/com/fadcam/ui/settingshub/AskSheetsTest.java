package com.fadcam.ui.settingshub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.lobby.RecentSlots;
import com.fadcam.ui.lobby.RecentsPrefs;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/** The sheets that ask one thing: a number, one of a few, on or off. What is answered is kept, and nothing else is. */
@RunWith(AndroidJUnit4.class)
public final class AskSheetsTest {
    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private SharedPreferencesManager prefs;
    private MainActivity main;
    private Fragment hub;

    @Before public void open() {
        Assume.assumeTrue("SKIPPED: emulators from Android 10 only: it skips the intro", Build.VERSION.SDK_INT >= 29
                && (Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")));
        prefs = SharedPreferencesManager.getInstance(in.getTargetContext());
        SharedPreferences kept = prefs.sharedPreferences;
        kept.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        picker(false);
        main = (MainActivity) in.startActivitySync(new Intent(in.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(4000);
        in.runOnMainSync(() -> SettingsHubFragment.openAt(main, SettingsKey.LOBBY_RECENTS));
        SystemClock.sleep(2500);
        hub = main.getSupportFragmentManager().findFragmentByTag(SettingsHubFragment.TAG);
        assertNotNull("Settings is open", hub);
    }

    @After public void close() {
        if (main != null) in.runOnMainSync(main::finish);
        picker(true);
    }

    /** With no folder picker on the phone the first-run folder step is not due, and the app itself is what is seen. */
    private void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try (android.os.ParcelFileDescriptor.AutoCloseInputStream s = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                    in.getUiAutomation().executeShellCommand("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p))) {
                while (s.read() >= 0) { }
            } catch (java.io.IOException ignored) { }
        }
        SystemClock.sleep(1000);
    }

    @Test public void aNumber() throws Exception {
        int[] got = {-1};
        in.runOnMainSync(() -> {
            main.getSupportFragmentManager().setFragmentResultListener("ask_test", main,
                    (k, b) -> got[0] = b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER));
            NumberInputBottomSheetFragment.newInstance("Film quality", 1, 50, 16, "Mbps", 4, 40, "Low", "Big files", "ask_test")
                    .show(main.getSupportFragmentManager(), "ask_test");
        });
        SystemClock.sleep(2500);
        picture("number");
        View sheet = front();
        EditText box = first(sheet, EditText.class, null);
        TextView ok = first(sheet, TextView.class, in.getTargetContext().getString(android.R.string.ok));
        assertNotNull(box);
        assertNotNull(ok);
        assertEquals("16", box.getText().toString());
        type(box, "51");
        assertFalse("too big cannot be saved", ok.isEnabled());
        assertNotNull("and it says why", first(sheet, TextView.class, in.getTargetContext().getString(R.string.ask_number_high, 50)));
        picture("number-too-big");
        type(box, "");
        assertFalse("nothing cannot be saved", ok.isEnabled());
        type(box, "99999999999");
        assertFalse("nor what is no number any more", ok.isEnabled());
        type(box, "45");
        assertNotNull("a warning is only a warning", first(sheet, TextView.class, "Big files"));
        in.runOnMainSync(ok::performClick);
        SystemClock.sleep(1000);
        assertEquals(45, got[0]);
        // Sliding away, with the keyboard, takes a slow emulator more than a second.
        // (its own box: Settings behind it has a search box too)
        for (int i = 0; i < 10 && box.isAttachedToWindow(); i++) SystemClock.sleep(500);
        assertFalse("the sheet is gone", box.isAttachedToWindow());
    }

    @Test public void oneOfAFew() throws Exception {
        RecentSlots.Mode was = RecentsPrefs.mode(main), other = was == RecentSlots.Mode.NEWEST ? RecentSlots.Mode.values()[0] == was
                ? RecentSlots.Mode.values()[1] : RecentSlots.Mode.values()[0] : RecentSlots.Mode.NEWEST;
        try {
            in.runOnMainSync(() -> SettingsSwitchSheets.lobbyRecents(hub));
            SystemClock.sleep(2000);
            picture("one-of-a-few");
            press(first(front(), TextView.class, main.getString(SettingsSwitchSheets.lobbyRecentsName(other))));
            SystemClock.sleep(1000);
            assertEquals(other, RecentsPrefs.mode(main));
        } finally {
            RecentsPrefs.setMode(main, was);
        }
    }

    @Test public void onOrOff() throws Exception {
        boolean was = prefs.sharedPreferences.getBoolean(SettingsSwitchSheets.KEY_AUTO_UPDATE, false);
        try {
            in.runOnMainSync(() -> SettingsSwitchSheets.updateCheck(hub));
            SystemClock.sleep(2000);
            CompoundButton box = first(front(), CompoundButton.class, null);
            assertEquals("it stands as it is kept", was, box.isChecked());
            press(box);
            SystemClock.sleep(500);
            picture("on-or-off");
            assertEquals(!was, prefs.sharedPreferences.getBoolean(SettingsSwitchSheets.KEY_AUTO_UPDATE, false));
            assertEquals("the box follows", !was, box.isChecked());
        } finally {
            prefs.sharedPreferences.edit().putBoolean(SettingsSwitchSheets.KEY_AUTO_UPDATE, was).commit();
        }
    }

    @Test public void everySheetOpens() throws Exception {
        String[] names = {"intro", "language", "handoff", "pictures"};
        Runnable[] all = {() -> SettingsSwitchSheets.showIntro(hub), () -> SettingsSwitchSheets.joybotLanguage(hub),
                () -> SettingsSwitchSheets.handoff(hub), () -> SettingsSwitchSheets.lobbyPictures(hub)};
        for (int i = 0; i < all.length; i++) {
            in.runOnMainSync(all[i]);
            SystemClock.sleep(1800);
            picture(names[i]);
            assertTrue(names[i] + ": a sheet stands over Settings", front() != main.getWindow().getDecorView());
            in.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            SystemClock.sleep(1200);
            assertTrue(names[i] + ": Back closes it", front() == main.getWindow().getDecorView());
        }
    }

    private void type(EditText box, String s) {
        in.runOnMainSync(() -> box.setText(s));
        SystemClock.sleep(200);
    }

    /** The nearest thing that takes a tap, from the words outward, as a finger would find it. */
    private void press(View v) {
        assertNotNull(v);
        View at = v;
        while (!at.isClickable() && at.getParent() instanceof View) at = (View) at.getParent();
        in.runOnMainSync(at::performClick);
    }

    private View front() {
        View[] out = new View[1];
        in.runOnMainSync(() -> {
            List<View> all = WindowInspector.getGlobalWindowViews();
            for (View v : all) if (v.isShown() || v == main.getWindow().getDecorView()) out[0] = v;
        });
        return out[0];
    }

    private static <T extends View> T first(View v, Class<T> kind, String words) {
        if (kind.isInstance(v) && v.isShown() && (words == null || v instanceof TextView && words.contentEquals(((TextView) v).getText()))) return kind.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            T t = first(((ViewGroup) v).getChildAt(i), kind, words);
            if (t != null) return t;
        }
        return null;
    }

    private void picture(String name) throws Exception {
        File dir = new File(in.getTargetContext().getFilesDir(), "motion-emu/ask");
        dir.mkdirs();
        Bitmap b = in.getUiAutomation().takeScreenshot();
        if (b == null) return;
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
