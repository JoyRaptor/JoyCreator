package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * A message on the main screen stands above the row of tabs, in every room that has one, and where no tabs are in sight
 * (the lobby, the camera's full picture) it stands where it always stood; over the Library it stands above its rows. Every line says where the
 * message ends and where the tabs begin. The messages are raised by the test itself, through the app's own JoyToast.
 * Pictures: files/avatar-emu/banner-above-tabs.
 */
@RunWith(AndroidJUnit4.class)
public class BannerAboveTabsTest extends MessageChecks {
    private static final String[] ROOM = {"capture", "classic records", "remote", "classic studio list", "settings", "detect"};
    private boolean gestures, arabic;

    @After public void usual() {
        if (gestures) Emu.shell("cmd overlay disable com.android.internal.systemui.navbar.gestural");
        if (arabic) app.getSharedPreferences(com.fadcam.Constants.PREFS_NAME, android.content.Context.MODE_PRIVATE).edit()
                .remove(com.fadcam.Constants.LANGUAGE_KEY).commit();
    }

    @Test public void aMessageStandsAboveTheTabs() throws Exception {
        out = Emu.dir("banner-above-tabs");
        com.fadcam.SharedPreferencesManager.getInstance(app).sharedPreferences.edit()
                .putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        Emu.turn();                                                            // (after the folder: its button must be on the screen)
        stay(true);
        for (int i = 0; i < ROOM.length; i++) {
            final int tab = i;
            step(ROOM[i], () -> stands(room(tab, null), ROOM[tab], "room-" + tab));
        }
        step("lobby", () -> stands(open(MainActivity.class, new Intent()), "lobby", "lobby"));
        step("library over detect", () -> {
            MainActivity m = room(5, null);
            ui(() -> { com.fadcam.ui.library.LibraryFragment.open(m, false); return null; });
            View over = m.findViewById(R.id.overlay_fragment_container);
            reach("the Library over the room", () -> over.getVisibility() == View.VISIBLE && over.getAlpha() > .99f);
            Emu.sleep(2500);
            stands(m, "library over detect", "library-over");
        });
        step("full picture", () -> {
            MainActivity m = room(0, null);
            after(() -> ui(() -> { m.setFullPicture(false); return null; }));
            ui(() -> { m.setFullPicture(true); return null; });
            Emu.sleep(2500);
            stands(m, "full picture", "full-picture");
        });
        step("keyboard", () -> {
            MainActivity m = room(5, null);
            screenKeyboard();
            ViewGroup host = m.findViewById(android.R.id.content);
            EditText field = ui(() -> {
                EditText e = new EditText(m);
                e.setHint("the test's own field");
                host.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
                return e;
            });
            after(() -> ui(() -> {
                m.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
                host.removeView(field);
                return null;
            }));
            for (int i = 0; i < 5 && keyboardTop() == 0; i++) {
                until(PATIENCE / 3, field::hasWindowFocus);
                ui(() -> { field.requestFocus(); return m.getSystemService(InputMethodManager.class).showSoftInput(field, 0); });
                until(PATIENCE / 5, () -> keyboardTop() > 0);
            }
            reach("the keyboard up", () -> keyboardTop() > 0);
            Emu.sleep(1200);
            stands(m, "detect, keyboard up", "keyboard");
        });
        step("gesture navigation", () -> {
            gestures = true;
            Emu.shell("cmd overlay enable com.android.internal.systemui.navbar.gestural");
            Emu.sleep(4000);
            stands(room(5, null), "detect, gesture navigation", "gestures");
            Emu.shell("cmd overlay disable com.android.internal.systemui.navbar.gestural");
            Emu.sleep(3000);
        });
        step("right to left", () -> {
            arabic = true;
            MainActivity m = room(5, "ar");
            check(ui(() -> m.findViewById(android.R.id.content).getLayoutDirection()) == View.LAYOUT_DIRECTION_RTL, "the room reads from right to left");
            stands(m, "detect, right to left", "right-to-left");
        });
        // Last: on this emulator the app dies when it next reads the folder with a new take in it (FFprobe is ARM code).
        step("a take running", () -> {
            MainActivity m = room(0, null);
            View record = m.findViewById(R.id.capture_record);
            boolean[] on = {true};
            after(() -> { if (on[0]) ui(() -> record.performClick()); Emu.sleep(3000); });
            ui(() -> record.performClick());
            Emu.sleep(6000);
            View clock = m.findViewById(R.id.capture_time_pill);
            check(ui(() -> clock != null && clock.isShown()), "a take is running (its clock is on the picture)");
            stands(m, "capture, a take running", "take-running");
            ui(() -> record.performClick());
            on[0] = false;
            Emu.sleep(3000);
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /** The main screen on one of its tabs; the classic Records and Studio list through their own door, or the Library opens instead. */
    private MainActivity room(int tab, String language) throws Exception {
        Intent i = new Intent();
        if (language != null) i.putExtra("debug_language", language);
        if (tab != 1 && tab != 3) i.putExtra("navigate_to_tab", tab);
        open(MainActivity.class, i);
        Emu.sleep(language == null ? 1500 : 6000);
        MainActivity m = Emu.resumed(MainActivity.class, 60_000);      // (in another language the screen is built a second time)
        if (m.getCurrentFragmentPosition() != tab) {
            ui(() -> {
                if (tab == 1 || tab == 3) m.openClassicTab(tab);
                else m.switchFragment(tab, false);
                return null;
            });
        }
        reach("tab " + tab, () -> m.getCurrentFragmentPosition() == tab);
        Emu.sleep(3500);
        return m;
    }

    /** Raises a message and writes down where it stands: off the tabs where they are in sight, else at its usual rest. */
    private void stands(MainActivity m, String name, String picture) throws Exception {
        String words = "Message check: " + name;
        ui(() -> { JoyToast.makeText(m, words, JoyToast.LENGTH_LONG).show(); return null; });
        message(words);
        settled();
        shot(picture);
        Rect c = card();
        ViewGroup host = m.findViewById(android.R.id.content);
        View tabs = m.findViewById(R.id.nav_container), over = m.findViewById(R.id.overlay_fragment_container);
        Rect t = rect(tabs), h = rect(host);
        float dp = ui(() -> m.getResources().getDisplayMetrics().density);
        int bars = ui(() -> {
            WindowInsetsCompat w = ViewCompat.getRootWindowInsets(host);
            return w == null ? 0 : w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime()).bottom;
        });
        int keys = keyboardTop();
        boolean covered = ui(() -> over != null && over.getVisibility() == View.VISIBLE);
        boolean inSight = ui(() -> tabs.isShown() && tabs.getHeight() > 0) && !covered && t.top < h.bottom && (keys == 0 || t.top < keys);
        String where = name + ": the message ends at " + c.bottom + ", its middle at x " + c.centerX() + " of " + h.width()
                + "; the screen ends at " + h.bottom + ", the bars and keyboard take " + bars + " px (" + dp + " px a dp); ";
        check(c.top >= 0 && (keys == 0 || c.bottom <= keys + 4), name + ": all of it is to be seen" + (keys > 0 ? "; the keyboard starts at " + keys : ""));
        View row = m.findViewById(R.id.capture_row);
        if (ui(() -> row != null && row.isShown() && row.getHeight() > 0)) {
            // the Capture room: the photo button, the red button, the lamp and the other camera are never under a message
            int top = rect(row).top, gap = top - c.bottom;
            check(gap >= 0, where + "the record row begins at " + top + (inSight ? ", the tabs at " + t.top : ", no tabs in sight") + ": "
                    + (gap >= 0 ? Math.round(gap / dp) + " dp clear of the row" : "it lies " + Math.round(-gap / dp) + " dp over the row"));
        } else if (ui(() -> { View dock = m.findViewById(R.id.library_dock); return dock != null && dock.isShown() && dock.getHeight() > 0; })) {
            int top = rect(m.findViewById(R.id.library_dock)).top, gap = top - c.bottom;
            check(gap >= 0, where + "the Library's rows begin at " + top + ": " + Math.round(gap / dp) + " dp clear of them");
        } else if (inSight) {
            int gap = t.top - c.bottom;
            check(gap >= 0, where + "the tabs begin at " + t.top + ": " + (gap >= 0 ? Math.round(gap / dp) + " dp clear of them"
                    : "it lies " + Math.round(-gap / dp) + " dp over them"));
        } else {
            // (the card's own edge is some 3 dp inside the 24 it keeps from the bars)
            int rest = h.bottom - bars - Math.round(24 * dp), off = rest - c.bottom;
            boolean there = off >= -2 && off <= Math.round(4 * dp);
            check(there, where + "no tabs in sight (" + (covered ? "covered" : keys > 0 ? "under the keyboard" : "none here")
                    + "): its usual rest is " + rest + ", it is " + Math.round(off / dp) + " dp above that" + (there ? "" : ": NOT AT ITS REST"));
        }
        hush();
    }
}
