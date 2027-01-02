package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.name;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
 * The small "Recording 0:09" at the top of the main window lies on nothing: not on a room's title, its back arrow or
 * Capture's tabs, on a phone upright and sideways, in the largest letters, on a tablet and right to left. Capture, which
 * shows the take's own time, has no second clock. Pictures: files/avatar-emu/hover/pill_*.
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
        LiveStrip.JOBS.dismiss(LiveJobs.Kind.RECORDING);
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

    /** A real take: Capture has one clock, its own; another room has the pill; and back. */
    @Test public void g_aTake() {
        calm(true);
        room();
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(5000);
        rig.shot("pill_take_1_capture");
        assertFalse("one clock in Capture, not two", shown(pill()));
        clear("take, Capture");
        go(MainActivity.TAB_LOBBY);
        until("the pill in the lobby", 8000, () -> shown(pill()));
        sleep(1500);
        rig.shot("pill_take_2_lobby");
        clear("take, the lobby");
        go(0);
        until("no second clock again", 8000, () -> !shown(pill()) && shown(byId(R.id.capture_time_pill)));
        main(() -> {
            OverlayNavUtil.show(activity(), new LookPageFragment(), "LookPageFragment");
            return null;
        });
        until("the pill over a page opened from Capture", 8000, () -> shown(pill()));
        sleep(1500);
        rig.shot("pill_take_3_page_over_capture");
        clear("take, a page over Capture");
        main(() -> {
            OverlayNavUtil.dismiss(activity());
            return null;
        });
        until("Capture again", 8000, () -> !shown(pill()));
        assertTrue("still filming", prefs.isRecordingInProgress());
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        // "Saved" comes once the film is closed and stays a few seconds, then its room is given back
        until("saved", 20_000, () -> says(R.string.livestrip_done_recording));
        until("the pill is gone", 15_000, () -> !shown(pill()));
        sleep(1500);
        assertEquals("the room has all its height again", bars(), (int) main(() -> byId(R.id.fragment_container).getPaddingTop()));
    }

    /** In the lobby: the pill's words open the running take and end nothing; its Stop, beside them, ends and keeps it. */
    @Test public void h_stoppedFromTheLobby() {
        calm(true);
        room();
        film();
        go(MainActivity.TAB_LOBBY);
        pillIn("the lobby");
        rig.shot("pill_stop_1_lobby");
        assertEquals("its Stop says what it does", rig.app.getString(R.string.livestrip_hover_stop), main(() -> String.valueOf(stop().getContentDescription())));
        assertTrue("its words say what they do", main(() -> String.valueOf(words().getContentDescription())).contains(rig.app.getString(R.string.livestrip_hover_open)));
        float d = rig.app.getResources().getDisplayMetrics().density;
        Rect s = place(stop()), w = place(words());
        assertTrue("as large as a finger: " + s, s.width() >= 44 * d - 1 && s.height() >= 44 * d - 1);
        assertFalse("and not over the words: " + s + " " + w, Rect.intersects(s, w));
        // the words, right beside the Stop: they open the take and end nothing
        HoverRig.tapAt(w.right - 3, w.centerY());
        until("Capture, on the take", 8000, () -> shown(byId(R.id.capture_time_pill)));
        sleep(2500);
        rig.shot("pill_stop_2_opened");
        assertTrue("still filming", prefs.isRecordingInProgress());
        go(MainActivity.TAB_LOBBY);
        pillIn("the lobby again");
        stopIt();
        rig.shot("pill_stop_3_saved");
        go(0);
        sleep(3000);
        assertFalse("Capture knows it is over", shown(byId(R.id.capture_time_pill)));
        rig.shot("pill_stop_4_capture");
    }

    /** The voice recorder: no second clock on its own page, and the same Stop in another room. */
    @Test public void i_theVoiceRecorderToo() {
        calm(true);
        room();
        com.fadcam.ui.capture.voice.VoiceEngine v = main(() -> com.fadcam.ui.capture.voice.VoiceEngine.get(rig.app));
        go(MainActivity.TAB_LOBBY);
        assertTrue("the microphone opens", main(v::record));
        until("the pill in the lobby", 8000, () -> shown(pill()));
        sleep(2500);
        rig.shot("pill_voice_1_lobby");
        tap(words());
        until("the voice recorder", 8000, () -> "audio".equals(prefs.sharedPreferences.getString("capture_ui_mode", "")) && !shown(pill()));
        sleep(1500);
        rig.shot("pill_voice_2_opened");
        assertTrue("still recording", main(v::isActive));
        go(MainActivity.TAB_LOBBY);
        main(() -> { v.pause(); return null; });
        pillIn("the lobby, paused");
        rig.shot("pill_voice_3_paused");
        tap(stop());
        until("stopped", 8000, () -> !main(v::isActive));
        rig.shot("pill_voice_4_saved");
    }

    /** Two cameras: the Stop goes to the recorder that has them, whichever page saw the take begin. */
    @Test public void j_twoCameras() {
        calm(true);
        room();
        org.junit.Assume.assumeTrue("SKIPPED: no two cameras at once here", shown(byId(R.id.capture_lens_both)));
        tap(byId(R.id.capture_lens_both));
        until("both are chosen", 5000, () -> prefs.getCameraSelection().isDual() && shown(byId(R.id.capture_both_box)));
        sleep(4000);
        film();
        go(MainActivity.TAB_LOBBY);
        pillIn("the lobby");
        rig.shot("pill_both_1_lobby");
        again();                                        // a window that never saw it begin, and Capture never opened in it
        pillIn("the lobby of a new window");
        assertTrue("still filming", prefs.isRecordingInProgress());
        stopIt();
        rig.shot("pill_both_2_saved");
    }

    /** "On its own": the pill says that it waits, its words open it and its Stop ends it. */
    @Test public void k_waitsForASound() {
        calm(true);
        prefs.setSoundTriggerEnabled(true);
        try {
            room();
            until("live", 25_000, CameraRoomCase::live);
            before = takes();
            tap(byId(R.id.capture_record));
            until("armed", 25_000, this::taking);
            sleep(6000);
            go(MainActivity.TAB_LOBBY);
            pillIn("the lobby");
            rig.shot("pill_waits_1_lobby");
            assertTrue("it says that it waits", says(R.string.livestrip_waits));
            tap(words());
            until("Capture, on the take", 8000, () -> shown(byId(R.id.capture_time_pill)));
            assertTrue("still armed", taking());
            go(MainActivity.TAB_LOBBY);
            pillIn("the lobby again");
            tap(stop());
            until("stopped", 25_000, () -> !taking());
            until("nothing left to stop", 8000, () -> !shown(stop()));
            rig.shot("pill_waits_2_over");
        } finally {
            prefs.setSoundTriggerEnabled(false);
        }
    }

    /** Paused, a take is still one: its words open it, paused as it was, and its Stop keeps it. */
    @Test public void m_pausedInCapture() {
        calm(true);
        room();
        film();
        tap(byId(R.id.capture_pause));
        until("paused", 10_000, () -> !prefs.isRecordingInProgress() && taking());
        go(MainActivity.TAB_LOBBY);
        pillIn("the lobby");
        rig.shot("pill_paused_1_lobby");
        tap(words());
        until("Capture, on the take", 8000, () -> shown(byId(R.id.capture_time_pill)));
        sleep(2000);
        rig.shot("pill_paused_2_opened");
        assertTrue("and it is not over there either", taking() && shown(byId(R.id.capture_time_pill)));
        go(MainActivity.TAB_LOBBY);
        pillIn("the lobby again");
        stopIt();
    }

    /** From the Library and from Settings: the same two, and the page over the room is gone when the take is there. */
    @Test public void l_fromTheLibrary() {
        calm(true);
        room();
        film();
        main(() -> { LibraryFragment.open(activity(), false); return null; });
        pillIn("the Library");
        tap(words());
        until("Capture, with nothing over it", 8000, () -> shown(byId(R.id.capture_time_pill)) && !shown(byId(R.id.overlay_fragment_container)));
        assertTrue("still filming", prefs.isRecordingInProgress());
        main(() -> { LibraryFragment.open(activity(), false); return null; });
        pillIn("the Library again");
        stopIt();
        rig.shot("pill_library_saved");
    }

    private void again() {
        rig.app.startActivity(new android.content.Intent(rig.app, MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
        sleep(2000);
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(2000);
        go(MainActivity.TAB_LOBBY);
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
        LiveStrip.JOBS.start(LiveJobs.Kind.RECORDING, SystemClock.elapsedRealtime());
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

    private void clear(String what) {
        List<String> w = under(what);
        assertTrue(w.toString(), w.isEmpty());
    }

    private void go(int tab) {
        main(() -> {
            activity().switchFragment(tab, false);
            return null;
        });
        sleep(1200);
    }

    private static int bars() {
        return main(() -> androidx.core.view.ViewCompat.getRootWindowInsets(activity().getWindow().getDecorView())
                .getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).top);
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

    private static TextView words() { return byId(R.id.live_pill_words) instanceof TextView ? (TextView) byId(R.id.live_pill_words) : null; }

    private static View stop() { return byId(R.id.live_pill_stop); }

    private void film() {
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(4000);
    }

    private void pillIn(String room) {
        until("the pill in " + room, 8000, () -> shown(pill()) && shown(stop()));
        sleep(1200);
    }

    private boolean says(int string) { return shown(pill()) && rig.app.getString(string).contentEquals(main(() -> words().getText())); }

    /** As the pill itself asks: the recorder's own word is off while a take is paused or waits. */
    private boolean taking() { return com.fadcam.ui.capture.Running.now(rig.app) != null; }

    private void stopIt() {
        tap(stop());
        until("stopped", 25_000, () -> !taking());
        until("one film more", 20_000, () -> takes().size() > before.size());
        until("saved", 8000, () -> says(R.string.livestrip_done_recording));
        assertFalse("nothing left to stop", shown(stop()));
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