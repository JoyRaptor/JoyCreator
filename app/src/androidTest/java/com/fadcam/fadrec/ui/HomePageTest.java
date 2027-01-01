package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.shortcuts.ShortcutsManager;
import com.fadcam.shortcuts.ShortcutsPreferences;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.ShortcutsSettingsFragment;
import com.fadcam.ui.livepage.HomePageFragment;
import cc.joycreator.clock.ClockChoices;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** "Shortcuts": the home screen on the page is what the phone gets, name, picture and clock. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class HomePageTest extends CameraRoomCase {

    /** It changes the person's own buttons, so never on somebody's own phone. */
    private static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
    }

    @Before public void start() {
        Assume.assumeTrue("SKIPPED: emulators only", emulator());
        clean();
    }

    @After public void end() {
        if (prefs != null && emulator()) clean();
    }

    private void clean() {
        ShortcutsPreferences own = new ShortcutsPreferences(rig.app);
        for (HomeShortcut s : HomeShortcut.all()) own.reset(s.id);
        ClockChoices w = new ClockChoices(rig.app);
        w.setTimeFormat(false);
        w.setShowDate(true);
        w.setDateFormat(ClockChoices.DATE_FORMAT_MONTH_DAY_YEAR);
        w.setShowArabicDate(false);
        w.setBlackBackground(false);
        w.setBranding(false);
    }

    private void show(Fragment f) {
        main(() -> {
            OverlayNavUtil.show(activity(), f, "test");
            return null;
        });
    }

    private void page() {
        room();
        show(new HomePageFragment());
        until("the page", 8000, () -> shown(byId(R.id.home_page)));
        sleep(1500);
    }

    private static View button(HomeShortcut s) {
        return main(() -> ((View) byId(R.id.home_page_look)).findViewWithTag(s));
    }

    private static String under(HomeShortcut s) {
        return main(() -> ((TextView) ((ViewGroup) button(s)).getChildAt(1)).getText().toString());
    }

    private static String text(int id) {
        return main(() -> ((TextView) byId(id)).getText().toString());
    }

    private static String now(String way) {
        return DateFormat.format(way, System.currentTimeMillis()).toString();
    }

    private String inPhonesMenu(HomeShortcut s) {
        for (ShortcutInfoCompat i : ShortcutManagerCompat.getDynamicShortcuts(rig.app)) {
            if (i.getId().equals(s.id)) return i.getShortLabel().toString();
        }
        return "";
    }

    private static View described(View v, String words) {
        if (v.getContentDescription() != null && words.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = described(((ViewGroup) v).getChildAt(i), words);
                if (f != null) return f;
            }
        }
        return null;
    }

    @Test public void a_aButtonIsMadeYours() {
        page();
        rig.shot("home_page");
        tap(button(HomeShortcut.STOP));
        until("what it does", 3000, () -> text(R.id.home_page_does).equals(rig.app.getString(R.string.home_page_stop)));
        open(R.id.home_page_name);
        main(() -> {
            EditText t = (EditText) byId(R.id.home_page_name_words);
            t.requestFocus();
            t.setText("Halt");
            return null;
        });
        until("the picture says so at once", 3000, () -> under(HomeShortcut.STOP).equals("Halt"));
        open(R.id.home_page_picture);
        until("the phone has the name", 5000, () -> inPhonesMenu(HomeShortcut.STOP).equals("Halt"));
        rig.shot("home_page_picture");
        View notes = main(() -> described((View) byId(R.id.home_page), rig.app.getString(R.string.app_icon_notes)));
        assertNotNull("the notes picture", notes);
        tap(notes);
        until("its picture", 3000, () -> new ShortcutsPreferences(rig.app).getCustomIconRes(HomeShortcut.STOP.id) == R.mipmap.ic_launcher_notes);
        sleep(600);
        rig.shot("home_page_yours");
    }

    @Test public void b_theClock() {
        ClockChoices w = new ClockChoices(rig.app);
        page();
        tap(byId(R.id.home_page_clock));
        until("the clock's own choices", 3000, () -> shown(byId(R.id.home_page_hours)) && !shown(byId(R.id.home_page_name)));
        rig.shot("home_page_clock");
        open(R.id.home_page_hours);
        chip(PageTouch.words().get(1));                 // the time itself: a minute may pass before it is read
        assertTrue("24 hours", w.is24HourFormat());
        assertEquals("the widget on the page too", "HH:mm",
                main(() -> ((TextClock) byId(R.id.clock_time)).getFormat24Hour().toString()));
        open(R.id.home_page_date_way);
        chip(now(ClockChoices.DATE_FORMAT_FULL_DAY_NO_YEAR));
        assertEquals(ClockChoices.DATE_FORMAT_FULL_DAY_NO_YEAR, w.getDateFormat());
        tap(byId(R.id.home_page_islamic));
        until("the Islamic date", 3000, () -> w.showArabicDate() && shown(byId(R.id.clock_date_arabic)));
        tap(byId(R.id.home_page_dark));
        until("dark behind it", 3000, w::hasBlackBackground);
        sleep(600);
        rig.shot("home_page_clock_dark");
        tap(byId(R.id.home_page_date));
        until("no date, and no way to write it", 3000, () -> !w.showDate() && !shown(byId(R.id.home_page_date_way)));
    }

    @Test public void c_everyButtonOpensSomething() {
        for (HomeShortcut s : HomeShortcut.all()) {
            assertNotNull(s.name(), rig.app.getPackageManager().resolveActivity(s.intent(rig.app), 0));
        }
        room();
        show(new ShortcutsSettingsFragment());          // FadCam's page, for the two side by side
        sleep(2500);
        rig.shot("home_page_before");
    }

    private int pictureOnThePhone(HomeShortcut s) {
        return new ShortcutsManager(rig.app).buildShortcut(s.id, s.intent(rig.app), s.picture, "x").getIcon().getResId();
    }

    /** A picture's number in the app is another one after every update: kept as a number, a button gets a strange picture. */
    @Test public void d_aPictureIsNoNumber() {
        SharedPreferences kept = rig.app.getSharedPreferences("shortcuts_prefs", Context.MODE_PRIVATE);
        String number = "iconRes_" + HomeShortcut.STOP.id;
        kept.edit().putInt(number, R.drawable.ic_language).commit();        // what an older version left
        assertEquals("its own picture, not whatever has that number now", HomeShortcut.STOP.picture, pictureOnThePhone(HomeShortcut.STOP));
        page();
        until("the number is cleared away", 15_000, () -> !kept.contains(number));
        tap(button(HomeShortcut.STOP));
        open(R.id.home_page_picture);
        View joy = main(() -> described((View) byId(R.id.home_page), rig.app.getString(R.string.theme_joycreator)));
        assertNotNull("Joy Creator's own picture", joy);
        tap(joy);
        until("its picture", 4000, () -> pictureOnThePhone(HomeShortcut.STOP) == R.mipmap.ic_launcher);
        for (Object v : kept.getAll().values()) assertFalse("a number is kept: " + kept.getAll(), v instanceof Integer);
    }
}
