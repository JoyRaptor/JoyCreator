package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertNotNull;

import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.ui.AppearanceSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.livepage.LookPageFragment;
import com.fadcam.ui.theme.ThemeChoices;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** "Appearance": theme and language are set where they are seen, and the app comes back to the page. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class LookPageTest extends CameraRoomCase {

    /** It changes the app's colours and language, so never on somebody's own phone. */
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
        prefs.sharedPreferences.edit().putString(Constants.PREF_APP_THEME, ThemeChoices.JOY).putString(Constants.LANGUAGE_KEY, "en").commit();
    }

    private void show(Fragment f) {
        main(() -> {
            OverlayNavUtil.show(activity(), f, "test");
            return null;
        });
    }

    private void page() {
        room();
        show(new LookPageFragment());
        until("the page", 8000, () -> shown(byId(R.id.look_page)));
        sleep(1500);
    }

    private static View described(View v, String words) {
        if (v == null) return null;
        if (v.isClickable() && v.isShown() && v.getContentDescription() != null && words.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = described(((ViewGroup) v).getChildAt(i), words);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static View card(String name) {
        return main(() -> described(byId(R.id.look_page), name));
    }

    @Test public void a_theme() {
        page();
        rig.shot("look_page");
        View dark = card("Faded Night");
        assertNotNull("the other theme", dark);
        tap(dark);
        until("it is kept", 4000, () -> ThemeChoices.DARK.equals(prefs.sharedPreferences.getString(Constants.PREF_APP_THEME, "")));
        until("the app comes back to the page, with that theme chosen", 20_000, () -> shown(byId(R.id.look_page))
                && card("Faded Night") != null && main(() -> card("Faded Night").isSelected()));
        sleep(1500);
        rig.shot("look_page_dark");
    }

    @Test public void c_language() {
        page();
        open(R.id.look_page_language);
        rig.shot("look_page_language");
        chip("Español");
        until("it is kept", 4000, () -> "es".equals(prefs.getLanguage()));
        until("the app comes back to the page, in Spanish", 20_000, () -> shown(byId(R.id.look_page))
                && main(() -> byId(R.id.look_page).getResources().getConfiguration().getLocales().get(0).getLanguage()).equals("es"));
        sleep(1500);
        rig.shot("look_page_spanish");
        chip("English");
        until("and back in English", 20_000, () -> shown(byId(R.id.look_page))
                && main(() -> byId(R.id.look_page).getResources().getConfiguration().getLocales().get(0).getLanguage()).equals("en"));
    }

    @Test public void d_before() {
        room();
        show(new AppearanceSettingsFragment());         // FadCam's page, for the two side by side
        sleep(2500);
        rig.shot("look_page_before");
    }
}
