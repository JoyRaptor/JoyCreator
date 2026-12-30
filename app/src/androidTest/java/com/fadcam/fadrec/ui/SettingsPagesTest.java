package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.NotificationSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.SecuritySettingsFragment;
import com.fadcam.ui.VideoPlayerSettingsFragment;
import com.fadcam.ui.capture.StampPageFragment;
import cc.joycreator.sound.SoundBar;
import com.fadcam.ui.livepage.LockPageFragment;
import com.fadcam.ui.livepage.NoticePageFragment;
import com.fadcam.ui.livepage.PlayLook;
import com.fadcam.ui.livepage.PlayPageFragment;
import com.fadcam.ui.player.PlayerActivity;
import com.guardanis.applock.AppLock;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

/** The video player, lock and notification pages: each shows what is set, and what is set is obeyed. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class SettingsPagesTest extends CameraRoomCase {
    private static final String SPEED = "pref_default_playback_speed", PIN = "2580";

    /** It takes away the Library's PIN, so never on somebody's own phone. */
    private static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
    }

    @Before public void start() {
        Assume.assumeTrue("SKIPPED: emulators only", emulator());
        clean();
    }

    private void clean() {
        prefs.sharedPreferences.edit().putFloat(SPEED, 1f).commit();
        prefs.setQuickSpeed(2f);
        prefs.setPlayerSeekSeconds(10);
        prefs.setPlayerControlsTimeoutSeconds(5);
        prefs.setAudioWaveformEnabled(true);
        prefs.setPlayerKeepScreenOn(true);
        prefs.setPlaybackMuted(false);
        prefs.setBackgroundPlaybackEnabled(false);
        prefs.setBackgroundPlaybackTimerSeconds(0);
        prefs.setAppLockEnabled(false);
        prefs.setCloakRecentsEnabled(false);
        prefs.setPrivacyBlackModeEnabled(false);
        prefs.setPrivacyBlackSwipeUpEnabled(true);
        prefs.setPrivacyBlackTripleTapEnabled(true);
        prefs.setPrivacyBlackLongPressEnabled(true);
        prefs.setNotificationPreset("default");
        prefs.setCustomNotificationTitle("");
        prefs.setCustomNotificationText("");
        prefs.setNotificationStopButtonHidden(false);
        main(() -> {
            if (AppLock.isEnrolled(rig.app)) AppLock.getInstance(rig.app).invalidateEnrollments();
            return null;
        });
    }

    @After public void leave() {
        if (prefs != null && emulator()) clean();
    }

    private void show(Fragment f, int until) {
        main(() -> {
            OverlayNavUtil.show(activity(), f, f.getClass().getSimpleName());
            return null;
        });
        if (until != 0) until("the page", 8000, () -> shown(byId(until)));
        sleep(1500);
    }

    /** FadCam's page, for the two side by side. */
    private void old(Fragment f, String name) {
        show(f, 0);
        rig.shot(name);
        main(() -> {
            OverlayNavUtil.dismiss(activity());
            return null;
        });
        sleep(1200);
    }

    private void leavePage(int page) {
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(page)));
    }

    private static String text(int id) {
        return main(() -> ((TextView) byId(id)).getText().toString());
    }

    @Test public void a_player() {
        calm(true);
        room();
        old(new VideoPlayerSettingsFragment(), "play_0_old");
        show(new PlayPageFragment(), R.id.play_page_look);
        PlayLook look = (PlayLook) byId(R.id.play_page_look);
        double was = main(look::at);
        sleep(1500);
        assertTrue("the film runs", main(look::at) != was);
        rig.shot("play_1_open");

        chip("2×");
        until("2f is kept", 5000, () -> prefs.sharedPreferences.getFloat(SPEED, 1f) == 2f);
        until("the picture runs at it", 5000, () -> main(look::speed) == 2f);
        chip("1×");

        open(R.id.play_page_hold);
        chip("4×");
        until("4f is kept", 5000, () -> prefs.getQuickSpeed() == 4f);
        until("the picture shows it", 1500, () -> main(look::speed) == 4f);
        rig.shot("play_2_hold");
        until("and goes back", 4000, () -> main(look::speed) == 1f);

        open(R.id.play_page_skip);
        chip("30 s");
        until("30 is kept", 5000, () -> prefs.getPlayerSeekSeconds() == 30);
        until("the skip button says 30", 5000, () -> text(R.id.play_page_skip_back).equals("replay_30"));
        rig.shot("play_3_skip");

        SoundBar wave = (SoundBar) byId(R.id.play_page_wave_view);
        tap(byId(R.id.play_page_wave));
        until("a plain line", 3000, () -> !prefs.isAudioWaveformEnabled() && main(wave::isPlain));
        rig.shot("play_4_plain");
        tap(byId(R.id.play_page_wave));
        until("the shape again", 3000, () -> prefs.isAudioWaveformEnabled() && !main(wave::isPlain));

        tap(byId(R.id.play_page_silent));
        until("sound off is said", 3000, () -> prefs.isPlaybackMuted() && shown(byId(R.id.play_page_off)));
        tap(byId(R.id.play_page_awake));
        until("the screen may sleep", 3000, () -> !prefs.isPlayerKeepScreenOn());
        tap(byId(R.id.play_page_behind));
        until("plays on", 3000, prefs::isBackgroundPlaybackEnabled);
        open(R.id.play_page_stop);
        chip("15 min");
        until("900 is kept", 5000, () -> prefs.getBackgroundPlaybackTimerSeconds() == 900);
        open(R.id.play_page_hide);
        rig.shot("play_5_all");
        chip("3 s");
        until("3 is kept", 5000, () -> prefs.getPlayerControlsTimeoutSeconds() == 3);
        android.view.View play = byId(R.id.play_page_play);
        android.view.ViewParent foot = play.getParent();
        tap(byId(R.id.play_page_middle));
        until("play stands in the middle of the film", 3000, () -> play.getParent() != foot && play.isShown());
        rig.shot("play_6_middle");
        tap(byId(R.id.play_page_middle));
        until("and at the foot again", 3000, () -> play.getParent() == foot && play.isShown());
        leavePage(R.id.play_page);
    }

    @Test public void b_lock() {
        calm(true);
        room();
        old(new SecuritySettingsFragment(), "lock_0_old");
        show(new LockPageFragment(), R.id.lock_page_look);
        rig.shot("lock_1_open");
        assertFalse("no PIN row before there is one", shown(byId(R.id.lock_page_pin)));
        tap(byId(R.id.lock_page_lock));
        sleep(2500);
        long asked = android.os.SystemClock.uptimeMillis();
        until("the keys come by themselves", 12_000, () -> shell("dumpsys input_method").contains("mInputShown=true"));
        android.util.Log.i("SettingsPages", "the PIN's keys after " + (android.os.SystemClock.uptimeMillis() - asked) + " ms more");
        sleep(800);
        rig.shot("lock_2_new_pin");
        pin();
        pin();
        until("locked", 6000, () -> prefs.isAppLockEnabled() && AppLock.isEnrolled(rig.app));
        until("its PIN row", 4000, () -> shown(byId(R.id.lock_page_pin)));
        sleep(600);
        rig.shot("lock_3_locked");

        tap(byId(R.id.lock_page_lock));
        sleep(2500);
        assertTrue("still locked until the PIN is given", prefs.isAppLockEnabled());
        pin();
        until("open again", 6000, () -> !prefs.isAppLockEnabled());

        open(R.id.lock_page_pin);
        tap(byId(R.id.lock_page_remove));
        sleep(2500);
        pin();
        until("no PIN", 6000, () -> !AppLock.isEnrolled(rig.app) && !shown(byId(R.id.lock_page_pin)));

        tap(byId(R.id.lock_page_black));
        until("the black screen is allowed", 3000, prefs::isPrivacyBlackModeEnabled);
        open(R.id.lock_page_leave);
        rig.shot("lock_4_black");
        chip("Three taps");
        chip("Hold");
        assertFalse(prefs.isPrivacyBlackTripleTapEnabled());
        assertFalse(prefs.isPrivacyBlackLongPressEnabled());
        chip("Swipe up");
        assertTrue("one way out always stays", prefs.isPrivacyBlackSwipeUpEnabled());

        tap(byId(R.id.lock_page_hide));
        until("hidden from open apps", 3000, () -> prefs.isCloakRecentsEnabled() && secure());
        tap(byId(R.id.lock_page_hide));
        until("and shown again", 3000, () -> !prefs.isCloakRecentsEnabled() && !secure());
        leavePage(R.id.lock_page);
    }

    private static boolean secure() {
        return main(() -> (activity().getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
    }

    private static void pin() {
        type(PIN);
        shell("input keyevent 66");
        sleep(1500);
    }

    /** What was typed has all arrived, letter by letter. */
    private static void arrived(int id) {
        until("every letter typed is there", 15_000, () -> text(id).equals("TESTharbour"));
    }

    private static void type(String s) {
        shell("input text " + s);
        sleep(2000);
    }

    @Test public void c_notice() {
        calm(true);
        room();
        old(new NotificationSettingsFragment(), "notice_0_old");
        show(new NoticePageFragment(), R.id.notice_page_card);
        rig.shot("notice_1_open");
        String plain = text(R.id.notice_page_card_title);
        chip(rig.app.getString(R.string.notification_preset_downloading));
        assertEquals("downloading", prefs.getNotificationPreset());
        until("the card says it", 2000, () -> !text(R.id.notice_page_card_title).equals(plain));
        chip("Your own words");
        tap(byId(R.id.notice_page_own_title));
        sleep(1500);
        type("TESTharbour");
        arrived(R.id.notice_page_own_title);
        until("the card follows", 2000, () -> text(R.id.notice_page_card_title).equals("TESTharbour"));
        assertEquals("the recorder gets the same", "TESTharbour", prefs.getNotificationTitle());
        rig.shot("notice_2_own");
        keysAway();
        tap(byId(R.id.notice_page_stop));
        until("no Stop button", 3000, () -> prefs.isNotificationStopButtonHidden() && !shown(byId(R.id.notice_page_card_stop)));
        tap(byId(R.id.notice_page_stop));
        until("a Stop button", 3000, () -> !prefs.isNotificationStopButtonHidden() && shown(byId(R.id.notice_page_card_stop)));
        leavePage(R.id.notice_page);
    }

    private void keysAway() {
        main(() -> {
            ((android.view.inputmethod.InputMethodManager) rig.app.getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(byId(R.id.livepage_stage).getWindowToken(), 0);
            return null;
        });
        sleep(1200);
    }

    /** A name for the watermark is typed on the keyboard, one letter after another. */
    @Test public void d_typingAWatermark() {
        String before = prefs.getWatermarkCustomText();
        try {
            calm(true);
            room();
            prefs.setWatermarkCustomText("");
            show(new StampPageFragment(), R.id.stamp_page_style);
            open(R.id.stamp_page_own_words);
            tap(byId(R.id.stamp_page_type));
            sleep(1500);
            type("TESTharbour");
            arrived(R.id.stamp_page_type);
            until("it is kept", 3000, () -> "TESTharbour".equals(prefs.getWatermarkCustomText()));
            keysAway();
            leavePage(R.id.stamp_page);
        } finally {
            prefs.setWatermarkCustomText(before == null ? "" : before);
        }
    }

    /** Sound off, a plain line and a screen that may sleep: the player itself does them. */
    @Test public void e_thePlayerObeys() throws Exception {
        calm(true);
        room();
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(9000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        until("one film, written to its end", 40_000, () -> {     // a slow machine is still writing for seconds after the stop
            if (fresh().size() != 1) return false;
            File f = fresh().iterator().next();
            long size = f.length();
            sleep(4000);
            return size > 0 && f.length() == size;
        });
        File film = PageTouch.aside(fresh().iterator().next());
        AtomicReference<PlayerActivity> seen = new AtomicReference<>();
        try {
            PlayerActivity p = play(film, seen);
            assertEquals("with sound, as before", 1f, volume(p), 0f);
            assertFalse(shown(byId(R.id.player_silent)));
            assertFalse(main(() -> ((SoundBar) p.findViewById(R.id.player_wave_view)).isPlain()));
            assertTrue("the screen stays on", main(() -> awake(p)));
            close(p);

            prefs.setPlaybackMuted(true);
            prefs.setAudioWaveformEnabled(false);
            prefs.setPlayerKeepScreenOn(false);
            seen.set(null);
            PlayerActivity q = play(film, seen);
            assertEquals("starts silent", 0f, volume(q), 0f);
            assertTrue(main(() -> ((SoundBar) q.findViewById(R.id.player_wave_view)).isPlain()));
            assertFalse("the screen may sleep", main(() -> awake(q)));
            assertFalse("a film opens with nothing on it", shown(byId(R.id.player_silent)));
            tap(byId(R.id.player_touch));
            until("a tap brings the button that says so", 3000, () -> shown(byId(R.id.player_silent)));
            rig.shot("player_silent");
            tap(byId(R.id.player_silent));
            until("one tap brings the sound back", 3000, () -> volume(q) == 1f && !shown(byId(R.id.player_silent)));
            close(q);
        } finally {
            film.delete();
        }
    }

    private PlayerActivity play(File film, AtomicReference<PlayerActivity> seen) {
        rig.app.startActivity(new Intent(rig.app, PlayerActivity.class).setData(Uri.fromFile(film)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the player", 15_000, () -> {
            View root = byId(R.id.player_root);
            if (root == null || !shown(root)) return false;
            android.content.Context c = root.getContext();
            while (!(c instanceof PlayerActivity)) c = ((android.content.ContextWrapper) c).getBaseContext();
            seen.set((PlayerActivity) c);
            return true;
        });
        until("it plays", 10_000, () -> main(() -> player(seen.get()).isPlaying()));
        return seen.get();
    }

    private static void close(PlayerActivity p) {
        main(() -> {
            p.finish();
            return null;
        });
        until("the player is away", 8000, () -> !shown(byId(R.id.player_root)));
        sleep(1500);
    }

    private static boolean awake(PlayerActivity p) {
        return (p.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
    }

    private static float volume(PlayerActivity p) {
        return main(() -> player(p).getVolume());
    }

    private static ExoPlayer player(PlayerActivity p) {
        try {
            Field f = PlayerActivity.class.getDeclaredField("player");
            f.setAccessible(true);
            return (ExoPlayer) f.get(p);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
