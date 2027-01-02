package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.name;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.library.LibraryFragment;
import com.fadcam.ui.livepage.LookPageFragment;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * The small pill of a running job at the top of the main window lies on nothing: not on a room's title, its back arrow or
 * Capture's tabs, on a phone upright and sideways, in the largest letters, on a tablet and right to left. What is
 * recorded has none: Joybot shows it (JoybotRecordsTest). Pictures: files/avatar-emu/hover/pill_*.
 */
@RunWith(AndroidJUnit4.class)
public class LivePillPlaceTest extends CameraRoomCase {
    private String letters, language;
    private boolean sized;

    /** In the lobby before this one: the new one says itself what is recorded, and no pill comes there. */
    @org.junit.BeforeClass public static void theLobbyBefore() { comic(false); }
    @org.junit.AfterClass public static void theNewLobby() { comic(true); }
    private static void comic(boolean on) {
        com.fadcam.ui.lobby.comic.ComicPrefs.setOn(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext(), on);
    }

    @After public void asItWas() {
        LiveStrip.JOBS.dismiss(LiveJobs.Kind.AI);
        if (letters != null) shell("settings put system font_scale " + (letters.isEmpty() || letters.equals("null") ? "1.0" : letters));
        if (sized) {
            shell("wm size reset");
            shell("wm density reset");
        }
        if (language != null) prefs.sharedPreferences.edit().putString(Constants.LANGUAGE_KEY, language).commit();
        sleep(1500);
    }

    @Test public void a_upright() { rooms("upright", false); }

    @Test public void b_sideways() {
        turn("lock 1");
        rooms("sideways", true);
    }

    @Test public void c_largestLetters() {
        large();
        rooms("letters", false);
    }

    @Test public void d_largestLettersSideways() {
        large();
        turn("lock 1");
        rooms("letters_sideways", true);
    }

    @Test public void e_tablet() {
        sized = true;
        shell("wm size 1600x2560");
        shell("wm density 320");
        sleep(2500);
        rooms("tablet", false);
    }

    @Test public void f_rightToLeft() {
        language = prefs.sharedPreferences.getString(Constants.LANGUAGE_KEY, "en");
        prefs.sharedPreferences.edit().putString(Constants.LANGUAGE_KEY, "ar").commit();
        rooms("arabic", false);
        assertEquals("right to left", View.LAYOUT_DIRECTION_RTL, (int) main(() -> activity().getWindow().getDecorView().getLayoutDirection()));
    }

    // ---- hands and eyes

    private void large() {
        letters = shell("settings get system font_scale").trim();
        shell("settings put system font_scale 2.0");
        sleep(2500);
    }

    private void rooms(String how, boolean wide) {
        room();
        assertEquals("the screen is held that way", wide, (boolean) main(() ->
                activity().getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE));
        List<String> wrong = new ArrayList<>();
        LiveStrip.JOBS.start(LiveJobs.Kind.AI, SystemClock.elapsedRealtime());
        look(how + "_capture", wrong);
        go(MainActivity.TAB_LOBBY);
        look(how + "_lobby", wrong);
        go(2);
        look(how + "_remote", wrong);
        go(4);
        look(how + "_settings", wrong);
        main(() -> {
            OverlayNavUtil.show(activity(), new LookPageFragment(), "LookPageFragment");
            return null;
        });
        look(how + "_page", wrong);
        main(() -> {
            OverlayNavUtil.dismiss(activity());
            return null;
        });
        sleep(800);
        main(() -> {
            LibraryFragment.open(activity(), false);
            return null;
        });
        look(how + "_library", wrong);
        assertTrue(how + ": " + wrong, wrong.isEmpty());
    }

    private void look(String what, List<String> wrong) {
        until("the pill, " + what, 8000, () -> shown(pill()));
        sleep(2500);
        rig.shot("pill_" + what);
        wrong.addAll(under(what));
    }

    private void go(int tab) {
        main(() -> {
            activity().switchFragment(tab, false);
            return null;
        });
        sleep(1200);
    }

    /** It lies in a holder of its own over the main window. */
    private static View pill() {
        return main(() -> {
            ViewGroup all = activity().findViewById(android.R.id.content);
            for (int i = all.getChildCount() - 1; i > 0; i--) {
                View v = all.getChildAt(i);
                if (v.findViewById(R.id.live_pill) != null) return v.findViewById(R.id.live_pill);
            }
            return null;
        });
    }

    /** What of the room in front lies under the pill: every word and everything that takes a touch. */
    private static List<String> under(String where) {
        View pill = pill();
        return main(() -> {
            List<String> out = new ArrayList<>();
            Rect p = new Rect();
            if (pill == null || !pill.getGlobalVisibleRect(p)) return out;
            if (p.width() < pill.getWidth() || p.height() < pill.getHeight()) out.add(where + ": the pill is not whole");
            View over = byId(R.id.overlay_fragment_container);
            meets(shown(over) ? over : byId(R.id.fragment_container), p, where, out);
            return out;
        });
    }

    private static void meets(View v, Rect pill, String where, List<String> out) {
        if (!v.isShown() || v.getAlpha() < 0.05f) return;
        Rect r = new Rect();
        boolean words = v instanceof TextView && ((TextView) v).length() > 0;
        boolean whole = pill.width() > 0 && v.getHeight() > pill.height() * 6;        // a page or a list, not a button on it
        if ((words || v.isClickable() && !whole) && v.getGlobalVisibleRect(r) && Rect.intersects(r, pill)) {
            out.add(where + ": " + name(v) + (words ? " \"" + ((TextView) v).getText() + "\"" : "") + " " + r.toShortString() + " under the pill " + pill.toShortString());
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) meets(((ViewGroup) v).getChildAt(i), pill, where, out);
    }
}