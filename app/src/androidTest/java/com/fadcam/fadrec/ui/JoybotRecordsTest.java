package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.capture.Running;
import com.fadcam.ui.capture.voice.VoiceEngine;
import com.fadcam.ui.joybot.JoybotRecords;
import com.fadcam.ui.library.LibraryFragment;
import com.fadcam.ui.lobby.JoybotView;
import com.fadcam.ui.lobby.arrival.JoybotOpen;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * While the camera or the microphone records Joybot is red on black in the rooms (a screen film: HoverScreenEndTest), yellow while it is paused or waits, before
 * anything else his disc can show, and his chat begins with what to do about it: stop it, go and see it, pause it. No pill. Pictures: files/avatar-emu/hover/joybot_*.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotRecordsTest extends CameraRoomCase {

    /** His idea's glow gives way and comes back; his chat's Stop ends and keeps the take. */
    @Test public void a_stoppedInHisChat() {
        calm(true);
        room();
        film();
        sleep(1500);
        assertTrue("in Capture he stays himself: the big button there is the red one", shown(orb()) && !red(orb()));
        rig.shot("joybot_room_capture");
        go(MainActivity.TAB_LOBBY);
        sign("lobby");
        View joy = orb();
        Assume.assumeTrue("SKIPPED: his button in the lobby is not his own view here", joy instanceof JoybotView);
        main(() -> { ((JoybotView) joy).setHasIdea(true); return null; });
        sleep(2500);
        assertTrue("an idea does not show through a recording", red(joy));
        rig.shot("joybot_1_idea_waits");
        net(false);                     // nobody to ask, and no key: his first buttons need neither
        chat();
        rig.shot("joybot_2_chat");
        assertTrue("where it is can be seen from here", shown(byId(R.id.joybot_take_show)) && shown(byId(R.id.joybot_take_rest)));
        tap(byId(R.id.joybot_take_stop));
        until("stopped", 25_000, () -> Running.now(rig.app) == null);
        until("one film more", 20_000, () -> takes().size() > before.size());
        until("nothing left to stop", 5000, () -> !shown(byId(R.id.joybot_take_stop)));
        rig.shot("joybot_3_stopped");
        HoverRig.shell("input keyevent 4");
        until("himself again", 15_000, () -> shown(orb()) && !red(orb()));
        sleep(1000);
        rig.shot("joybot_4_himself");
    }

    /** From the Library: "Show me" goes to the take, which runs on; paused, he is yellow and it can go on from his chat. */
    @Test public void b_showMeAndPause() {
        calm(true);
        room();
        film();
        main(() -> { LibraryFragment.open(activity(), false); return null; });
        sleep(2500);
        sign("library");
        chat();
        tap(byId(R.id.joybot_take_show));
        until("Capture, on the take", 15_000, () -> shown(byId(R.id.capture_time_pill)) && !shown(byId(R.id.overlay_fragment_container)));
        assertTrue("still filming", prefs.isRecordingInProgress());
        sleep(1500);
        rig.shot("joybot_5_shown");
        go(MainActivity.TAB_LOBBY);
        chat();
        tap(byId(R.id.joybot_take_rest));
        until("paused", 10_000, () -> Running.now(rig.app) != null && Running.now(rig.app).paused);
        until("the button goes on with it now", 5000, () -> shown(byId(R.id.joybot_take_rest))
                && rig.app.getString(R.string.joybot_take_resume).contentEquals(main(() -> ((android.widget.TextView) byId(R.id.joybot_take_rest)).getText())));
        // the lobby can be seen behind his chat, so its panel knows as well
        until("Capture's panel says paused", 5000, () -> panelSays(rig.app.getString(R.string.lobby_comic_paused)));
        rig.shot("joybot_6_paused_chat");
        tap(byId(R.id.joybot_take_rest));
        until("it films again", 15_000, () -> Running.now(rig.app) != null && !Running.now(rig.app).paused);
        tap(byId(R.id.joybot_take_rest));
        until("paused again", 15_000, () -> Running.now(rig.app) != null && Running.now(rig.app).paused);
        HoverRig.shell("input keyevent 4");
        sign("lobby_paused", true);
        assertEquals("a screen reader hears it", rig.app.getString(R.string.joybot_records_rests), main(() -> String.valueOf(androidx.core.view.ViewCompat.getStateDescription(orb()))));
        again();                                                    // a window that never saw the take, nor its rest
        sign("lobby_paused_again", true);
        chat();
        tap(byId(R.id.joybot_take_stop));
        until("stopped", 25_000, () -> Running.now(rig.app) == null);
        until("one film more", 20_000, () -> takes().size() > before.size());
    }

    /** "On its own": armed and waiting is a recording too, and there is nothing to pause. */
    @Test public void c_waitsForASound() {
        calm(true);
        prefs.setSoundTriggerEnabled(true);
        try {
            room();
            until("live", 25_000, CameraRoomCase::live);
            tap(byId(R.id.capture_record));
            until("armed", 25_000, () -> Running.now(rig.app) != null);
            sleep(6000);
            go(MainActivity.TAB_LOBBY);
            sign("waits", true);
            chat();
            rig.shot("joybot_7_waits_chat");
            assertFalse("nothing to pause", shown(byId(R.id.joybot_take_rest)));
            tap(byId(R.id.joybot_take_stop));
            until("stopped", 25_000, () -> Running.now(rig.app) == null);
        } finally {
            prefs.setSoundTriggerEnabled(false);
        }
    }

    /** Two cameras, and a window that never saw the take begin. */
    @Test public void d_twoCameras() {
        calm(true);
        room();
        Assume.assumeTrue("SKIPPED: no two cameras at once here", shown(byId(R.id.capture_lens_both)));
        tap(byId(R.id.capture_lens_both));
        until("both are chosen", 5000, () -> prefs.getCameraSelection().isDual() && shown(byId(R.id.capture_both_box)));
        sleep(4000);
        film();
        again();
        sign("both");
        chat();
        tap(byId(R.id.joybot_take_stop));
        until("stopped", 25_000, () -> Running.now(rig.app) == null);
        until("one film more", 20_000, () -> takes().size() > before.size());
    }

    /** The voice recorder: paused and going on from his chat, and "Show me" opens it. */
    @Test public void e_theVoiceRecorder() {
        calm(true);
        room();
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        go(MainActivity.TAB_LOBBY);
        assertTrue("the microphone opens", main(v::record));
        sign("voice");
        chat();
        tap(byId(R.id.joybot_take_rest));
        until("paused", 8000, () -> main(v::isPaused));
        sleep(1500);
        tap(byId(R.id.joybot_take_rest));
        until("it goes on", 8000, () -> main(v::isActive) && !main(v::isPaused));
        tap(byId(R.id.joybot_take_show));
        until("the voice recorder", 15_000, () -> shown(byId(R.id.capture_voice_slot)));
        sleep(1500);
        rig.shot("joybot_8_voice_shown");
        assertTrue("still recording", main(v::isActive));
        main(() -> { v.stop(); return null; });
        until("himself again", 8000, () -> !shown(orb()) || !red(orb()));
    }

    /** He wears it in the rooms that are screens of their own, upright and sideways. */
    @Test public void f_everyRoom() {
        calm(true);
        room();
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        assertTrue("the microphone opens", main(v::record));
        StringBuilder bad = new StringBuilder();
        for (String[] r : new String[][]{{"JoyBrush", "cc.joycreator.joybrush.android.JoyBrushActivity"},
                {"Studio", "com.fadcam.ui.faditor.FaditorEditorActivity"}, {"TitleScreen", "cc.joycreator.textlab.TextLabActivity"},
                {"MusicScape", "com.fadcam.vislab.room.VisLabActivity"}, {"Avatar", "cc.joycreator.avatar.AvatarRoomActivity"},
                {"SpriteLab", "com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity"}, {"StoryBoard", "com.fadcam.ui.library.StoryBoardActivity"}}) {
            for (String way : new String[]{"free", "lock 1"}) {
                boolean up = way.equals("free");
                turn(up ? "lock 0" : way);
                if (up) rig.app.startActivity(new android.content.Intent().setClassName(rig.app, r[1])
                        .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true)
                        // Sprite Lab without a sheet asks for a picture, and closes when nothing can give one.
                        .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true)
                        .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_EXAMPLE, com.fadcam.ui.lobby.hero.HeroExample.SPRITE)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                sleep(up ? 9000 : 4000);
                long late = android.os.SystemClock.uptimeMillis() + 20_000;     // a slow machine is still opening the room
                while ((inFront(r[1]) == null || seen(inFront(r[1])) != RED) && android.os.SystemClock.uptimeMillis() < late) sleep(500);
                View joy = inFront(r[1]);
                if (joy == null || seen(joy) != RED) bad.append(r[0]).append(up ? " upright" : " sideways").append(joy == null ? ": no Joybot; " : ": not red; ");
                rig.shot("joybot_in_" + r[0] + (up ? "" : "_sideways"));
            }
            turn("lock 0");
            sleep(1500);
        }
        main(() -> { v.stop(); return null; });
        assertEquals("rooms that do not say it", "", bad.toString());
    }

    /** While somebody draws he stands still, and goes on after; and the menu over the lock screen can stop it too. */
    @Test public void g_restsForAStroke() {
        calm(true);                                        // he moves without Android's animations as well
        room();
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        assertTrue("the microphone opens", main(v::record));
        go(MainActivity.TAB_LOBBY);                        // in Capture he stays himself
        sign("stroke");
        assertTrue("he moves", moves());
        cc.joycreator.joybrush.android.JoyBrushEvents.setTouching(true);
        try { assertFalse("a stroke has the frames to itself", moves()); }
        finally { cc.joycreator.joybrush.android.JoyBrushEvents.setTouching(false); }
        assertTrue("and on he goes", moves());
        Runnable stop = main(cc.joycreator.joybrush.android.JoyBrushEvents::stopper);
        assertTrue("there is something to stop", stop != null);
        main(() -> { stop.run(); return null; });
        until("stopped", 15_000, () -> Running.now(rig.app) == null);
        assertTrue("and then there is not", main(cc.joycreator.joybrush.android.JoyBrushEvents::stopper) == null);
    }

    /** Over the lock screen his chat may not open: the menu there begins with Stop, and Stop ends the recording. */
    @Test public void h_overTheLockScreen() {
        calm(true);
        room();
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        assertTrue("the microphone opens", main(v::record));
        String locked = "cc.joycreator.joybrush.android.quicksketch.LockedJoyBrushActivity";
        rig.app.startActivity(new android.content.Intent().setClassName(rig.app, locked).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        until("red in the sketch over the lock screen", 25_000, () -> inFront(locked) != null && seen(inFront(locked)) == RED);
        // A drawing that is still being opened closes what was opened over it, and a slow machine takes twenty seconds
        // to open one: whoever finds the menu gone again taps again, so does this.
        sleep(6000);
        for (int i = 0; i < 5; i++) {
            if (!shown(words("Stop recording"))) HoverRig.tapTwice(inFront(locked), () -> shown(words("Stop recording")));
            sleep(1500);
            if (shown(words("Stop recording"))) break;
            sleep(4000);
        }
        rig.shot("joybot_9_lock_screen_menu");
        until("Stop in the menu", 8000, () -> shown(words("Stop recording")));
        View stop = words("Stop recording");
        for (View w : new View[]{words("Brush"), words("Kids")}) if (shown(w)) assertTrue("Stop stands first", top(stop) < top(w));
        tap(stop);
        until("stopped", 15_000, () -> Running.now(rig.app) == null);
        end(inFront(locked));
    }

    /** The phone on its side: his chat is another one there, and Stop still stands first and whole, at the largest text too. */
    @Test public void i_sidewaysChat() {
        calm(true);
        room();
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        assertTrue("the microphone opens", main(v::record));
        for (String size : new String[]{"1.0", "2.0"}) {
            HoverRig.shell("settings put system font_scale " + size);
            turn("lock 1");
            sleep(3000);
            again();
            chat();
            rig.shot("joybot_10_sideways_chat_" + size.charAt(0));
            View stop = byId(R.id.joybot_take_stop);
            android.graphics.Rect seen = new android.graphics.Rect(), row = new android.graphics.Rect();
            main(() -> { stop.getGlobalVisibleRect(seen); byId(R.id.chat_chips_scroll).getGlobalVisibleRect(row); return null; });
            assertEquals("a phone on its side", android.content.res.Configuration.ORIENTATION_LANDSCAPE, (int) main(() -> stop.getResources().getConfiguration().orientation));
            assertEquals("Stop is whole, text " + size, main(() -> stop.getWidth() + "x" + stop.getHeight()), seen.width() + "x" + seen.height());
            assertTrue("in its row " + row + " " + seen, row.contains(seen));
            if (stop instanceof android.widget.TextView) assertFalse("its words are whole, text " + size, main(() -> {
                android.text.Layout l = ((android.widget.TextView) stop).getLayout();
                return l == null || l.getEllipsisCount(l.getLineCount() - 1) > 0 || l.getHeight() > stop.getHeight();
            }));
            assertTrue("something to tap", seen.height() >= 32 * stop.getResources().getDisplayMetrics().density);
            if (size.equals("2.0")) tap(stop);
            else HoverRig.shell("input keyevent 4");
            sleep(1500);
        }
        until("stopped", 15_000, () -> Running.now(rig.app) == null);
    }

    private static int top(View v) { int[] at = new int[2]; v.getLocationOnScreen(at); return at[1]; }

    /** Closes the screen this stands in. */
    private static void end(View v) {
        android.content.Context c = v == null ? null : v.getContext();
        while (c instanceof android.content.ContextWrapper && !(c instanceof android.app.Activity)) c = ((android.content.ContextWrapper) c).getBaseContext();
        if (c instanceof android.app.Activity) ((android.app.Activity) c).runOnUiThread(((android.app.Activity) c)::finish);
    }

    /** The first text with just these words in a window that can be seen: the app's page behind has the same ones. */
    private static View words(String says) {
        return main(() -> {
            for (View w : HoverRig.windows()) {
                View v = w.getWindowVisibility() == View.VISIBLE ? words(w, says) : null;
                if (v != null) return v;
            }
            return null;
        });
    }

    private static View words(View in, String says) {
        if (in.getVisibility() != View.VISIBLE) return null;
        if (in instanceof android.widget.TextView && says.contentEquals(((android.widget.TextView) in).getText())) return in;
        if (in instanceof android.view.ViewGroup) for (int k = 0; k < ((android.view.ViewGroup) in).getChildCount(); k++) {
            View v = words(((android.view.ViewGroup) in).getChildAt(k), says);
            if (v != null) return v;
        }
        return null;
    }

    /** Nothing that can be seen stands before it in its row. */
    static boolean standsFirst(View v) {
        return main(() -> {
            android.view.ViewGroup row = (android.view.ViewGroup) v.getParent();
            for (int k = 0; k < row.getChildCount(); k++) if (row.getChildAt(k).getVisibility() == View.VISIBLE) return row.getChildAt(k) == v;
            return false;
        });
    }

    private static boolean moves() {
        Bitmap a = face();
        for (int k = 0; k < 6; k++) { sleep(300); if (!a.sameAs(face())) return true; }
        return false;
    }

    private static Bitmap face() {
        View v = orb();
        return main(() -> {
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        });
    }

    /** His button in that screen, when that screen is there. */
    private static View inFront(String screen) {
        return main(() -> {
            View found = null;
            for (View w : HoverRig.windows()) {
                if (w.getWindowVisibility() != View.VISIBLE) continue;
                android.content.Context c = w.findViewById(android.R.id.content) == null ? null : w.findViewById(android.R.id.content).getContext();
                while (c instanceof android.content.ContextWrapper && !(c instanceof android.app.Activity)) c = ((android.content.ContextWrapper) c).getBaseContext();
                View in = c != null && c.getClass().getName().equals(screen) ? tagged(w) : null;
                if (in != null) found = in;
            }
            return found;
        });
    }

    // ---- hands and eyes

    private static void net(boolean on) {
        HoverRig.shell("svc wifi " + (on ? "enable" : "disable"));
        HoverRig.shell("svc data " + (on ? "enable" : "disable"));
        sleep(1500);
    }

    @org.junit.After public void again_online() {
        main(() -> { VoiceEngine v = VoiceEngine.get(rig.app); if (v.isActive()) v.stop(); return null; });     // a failed one may not spoil the next
        net(true);
        HoverRig.shell("settings put system font_scale 1.0");
        turn("lock 0");
        turn("free");
    }

    private void film() {
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(4000);
    }

    /** The app's window closed and opened again. */
    private void again() {
        rig.app.startActivity(new android.content.Intent(rig.app, MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
        sleep(2000);
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(2000);
        go(MainActivity.TAB_LOBBY);
    }

    private void go(int tab) {
        main(() -> { activity().switchFragment(tab, false); return null; });
        sleep(1500);
    }

    private void sign(String room) { sign(room, false); }

    private void sign(String room, boolean rests) {
        until("Joybot is " + (rests ? "yellow, " : "red, ") + room, 10_000, () -> shown(orb()) && seen(orb()) == (rests ? YELLOW : RED));
        sleep(800);
        rig.shot("joybot_room_" + room);
        assertFalse("and no pill, " + room, shown(byId(R.id.live_pill)));
    }

    private void chat() {
        until("his button", 10_000, () -> shown(orb()));
        sleep(1200);
        tap(orb());
        until("his chat begins with the recording", 20_000, () -> shown(byId(R.id.joybot_take_stop)));
        assertTrue("Stop stands first", standsFirst(byId(R.id.joybot_take_stop)));
        sleep(1500);
    }

    /** One of the lobby's panels says this to a screen reader, also while another window lies over the lobby. */
    private static boolean panelSays(String words) {
        return main(() -> {
            MainActivity a = null;
            for (androidx.test.runner.lifecycle.Stage s : new androidx.test.runner.lifecycle.Stage[]{androidx.test.runner.lifecycle.Stage.PAUSED, androidx.test.runner.lifecycle.Stage.RESUMED}) {
                for (android.app.Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s)) {
                    if (x instanceof MainActivity) a = (MainActivity) x;
                }
            }
            android.view.ViewGroup lobby = a == null ? null : a.findViewById(R.id.lobby_comic);
            for (int i = 0; lobby != null && i < lobby.getChildCount(); i++) {
                CharSequence says = lobby.getChildAt(i).getContentDescription();
                if (says != null && says.toString().contains(words)) return true;
            }
            return false;
        });
    }

    /** His button in the room in front. */
    static View orb() {
        return main(() -> {
            View all = byId(R.id.nav_container);
            return all == null ? null : tagged(all.getRootView());
        });
    }

    private static View tagged(View v) {
        if (!v.isShown()) return null;
        if (JoybotOpen.BUTTON_TAG.equals(v.getTag())) return v;
        View found = null;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View in = tagged(((ViewGroup) v).getChildAt(i));
            if (in != null) found = in;                    // the one on top
        }
        return found;
    }

    private static final int HIMSELF = 0, RED = 1, YELLOW = 2;

    static boolean red(View v) { return seen(v) == RED; }

    /** As it is seen: a black disc with one colour in it, and no other. */
    private static int seen(View v) {
        if (v == null || v.getWidth() == 0) return HIMSELF;
        return main(() -> {
            if (!JoybotRecords.covers(v)) return HIMSELF;
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            int red = 0, yellow = 0, black = 0, other = 0;
            float r = Math.min(b.getWidth(), b.getHeight()) / 2f - 3;
            for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
                if (Math.hypot(x + .5 - b.getWidth() / 2f, y + .5 - b.getHeight() / 2f) > r) continue;
                int p = b.getPixel(x, y), R = Color.red(p), G = Color.green(p), B = Color.blue(p);
                if (R < 30 && G < 30 && B < 30) black++;
                else if (R > G && G > B && G > R * .55f) yellow++;
                else if (R > G && R > B) red++;
                else other++;
            }
            if (other > 0 || black <= red + yellow) return HIMSELF;
            return red > 60 && yellow == 0 ? RED : yellow > 60 && red == 0 ? YELLOW : HIMSELF;
        });
    }
}
