package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.text.Html;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.util.Size;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.Utils;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.AboutFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.PrivacyBlackActivity;
import com.fadcam.ui.TipsCarouselFragment;
import com.fadcam.ui.utils.NewFeatureManager;
import com.fadcam.utils.DeviceHelper;
import com.fadcam.utils.RuntimeCompat;
import com.fadcam.utils.ServiceStartPolicy;
import com.fadcam.utils.ServiceUtils;
import com.fadcam.utils.StorageInfoCache;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;
import org.junit.runner.RunWith;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The small things: classic About, the tips, the black screen, and the helpers the rest of the app leans on. */
@RunWith(AndroidJUnit4.class)
public class BitsOnPhoneTest extends CameraRoomCase {

    @Test public void about() throws Exception {
        String was = prefs.sharedPreferences.getString(Constants.PREF_APP_THEME, null);
        try {
            for (String theme : new String[]{"Joy Creator", "Faded Night"}) about(theme);
        } finally {
            if (was == null) prefs.sharedPreferences.edit().remove(Constants.PREF_APP_THEME).commit();
            else prefs.sharedPreferences.edit().putString(Constants.PREF_APP_THEME, was).commit();
        }
    }

    private void about(String theme) throws Exception {
        String as = "about_" + theme.replace(" ", "_").toLowerCase(Locale.ROOT);
        prefs.sharedPreferences.edit().putString(Constants.PREF_APP_THEME, theme).commit();
        room();
        main(() -> {
            OverlayNavUtil.show(activity(), new AboutFragment(), "test");
            return null;
        });
        until("About", 8000, () -> shown(byId(R.id.app_version)));
        sleep(1500);
        rig.shot(as);
        String name = rig.app.getPackageManager().getPackageInfo(rig.app.getPackageName(), 0).versionName, version = words(R.id.app_version);
        assertTrue(version, version.contains(name) && version.contains(rig.app.getPackageName()));
        Spanned credit = main(() -> (Spanned) ((TextView) byId(R.id.tvAboutFooter)).getText());
        assertEquals("Based on FadCam by FadSec Lab", credit.toString());
        ClickableSpan[] links = credit.getSpans(0, credit.length(), ClickableSpan.class);
        assertEquals(1, links.length);
        assertEquals("FadSec Lab", credit.subSequence(credit.getSpanStart(links[0]), credit.getSpanEnd(links[0])).toString());
        assertTrue(byId(R.id.source_code_button).hasOnClickListeners());
        assertTrue(byId(R.id.check_updates_button).hasOnClickListeners());
        assertEquals("no address to write to yet", View.GONE, byId(R.id.email_text).getVisibility());
        assertEquals(View.GONE, byId(R.id.contact_heading).getVisibility());

        View card = byId(R.id.privacy_info_card);
        ScrollView page = (ScrollView) byId(R.id.scroll_view);
        main(() -> {
            page.scrollTo(0, Math.max(0, card.getTop() - page.getHeight() / 2));
            return null;
        });
        sleep(700);
        tap(byId(R.id.privacy_info_header));
        until("the answers open", 5000, () -> shown(byId(R.id.privacy_info_content)));
        sleep(1800);
        assertEquals("the arrow turns", 180f, byId(R.id.expand_icon).getRotation(), 0.1f);
        String all = words(R.id.privacy_info_content);
        for (int i : new int[]{R.array.questions_array, R.array.answers_array}) {
            for (String s : rig.app.getResources().getStringArray(i)) {
                String bare = Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().trim();
                assertTrue(bare, all.contains(bare));
            }
        }
        rig.shot(as + "_open");
        tap(byId(R.id.privacy_info_header));
        until("and close", 5000, () -> !shown(byId(R.id.privacy_info_content)));
        main(() -> page.fullScroll(View.FOCUS_DOWN));
        sleep(900);
        rig.shot(as + "_end");
        tap(byId(R.id.back_button));
        until("back", 5000, () -> !shown(byId(R.id.app_version)));
    }

    @Test public void tips() {
        room();
        main(() -> {
            TipsCarouselFragment.newInstance().show(activity().getSupportFragmentManager(), "tips");
            return null;
        });
        until("the tips", 8000, () -> shown(byId(R.id.btn_next_tip)));
        sleep(1500);
        rig.shot("tips_first");
        int n = rig.app.getResources().getStringArray(R.array.tips_joycreator).length;
        assertEquals(n, ((ViewGroup) byId(R.id.dots_indicator)).getChildCount());
        assertFalse("nothing before the first", byId(R.id.btn_previous_tip).isEnabled());
        for (int i = 1; i < n; i++) {
            String want = (i + 1) + "/" + n;
            tap(byId(R.id.btn_next_tip));
            until("tip " + want, 5000, () -> HoverRig.allById(R.id.tip_counter).stream().anyMatch(v -> want.contentEquals(((TextView) v).getText())));
            sleep(500);
            if (i == 1) {
                assertTrue(byId(R.id.btn_previous_tip).isEnabled());
                rig.shot("tips_second");
            }
        }
        until("the last says so", 3000, () -> rig.app.getString(R.string.done).equals(words(R.id.btn_next_label)));
        rig.shot("tips_last");
        tap(byId(R.id.btn_previous_tip));
        until("and a step back takes it away", 3000, () -> rig.app.getString(R.string.next).equals(words(R.id.btn_next_label)));
        sleep(600);
        tap(byId(R.id.btn_next_tip));
        until("the end again", 3000, () -> rig.app.getString(R.string.done).equals(words(R.id.btn_next_label)));
        sleep(600);
        tap(byId(R.id.btn_next_tip));
        until("done closes them", 5000, () -> !shown(byId(R.id.btn_next_tip)));
    }

    /** One mistake does not hide the rest: what fails here is told at the end, and the test goes on. */
    @Rule public final ErrorCollector faults = new ErrorCollector();

    private interface Step { void go() throws Exception; }

    private void step(Step s) {
        try {
            s.go();
        } catch (Throwable t) {
            faults.addError(t);
        }
    }

    @Test public void blackScreen() {
        room();
        ways(true);
        prefs.setPrivacyBlackTripleTapEnabled(true);
        float x = rig.w / 2f, y = rig.h / 2f;
        Runnable tap = () -> {
            for (int i = 0; i < 3; i++) down(x, y);
        }, swipe = () -> flick(x, rig.h * 0.7f, rig.h * 0.3f), hold = () -> HoverRig.drag(x, y, x, y, 1500);
        try {
            step(() -> {
                black();
                sleep(4000);            // its word has gone
                rig.shot("black");
                assertEquals("black", 0xFF000000, HoverRig.screen().getPixel(rig.w / 2, rig.h / 3));
                HoverRig.quickTap(x, y);
                sleep(1200);
                assertTrue("one tap is not enough", isBlack());
            });
            leads("three taps", tap);
            leads("a swipe up", swipe);
            leads("a long press", hold);

            ways(false);
            step(() -> {
                black();
                hold.run();
                sleep(700);
                assertTrue("a long press that is turned off does nothing", isBlack());
            });
            step(() -> {
                black();
                swipe.run();
                sleep(1200);
                assertTrue("a swipe that is turned off does nothing", isBlack());
            });
            leads("the one that is left", tap);
        } finally {
            ways(true);
            away();
        }
    }

    private void leads(String how, Runnable hand) {
        step(() -> {
            black();
            hand.run();
            until(how, 5000, () -> !isBlack());
        });
    }

    private static void away() {
        main(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                if (a instanceof PrivacyBlackActivity) a.finish();
            }
            return null;
        });
    }

    /** A quick tap without HoverRig's rest after it: three must fit in a second. */
    private static void down(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            SystemClock.sleep(50);
        }
    }

    /**
     * A swipe that is still moving as the finger leaves, five times as fast as the black screen asks (50 px, 100 px a second) and as
     * Android does before it calls it a swipe, by the phone's own measure. HoverRig's rests before it leaves: its speed is told beside it.
     */
    private void flick(float x, float from, float to) {
        List<MotionEvent> hand = new ArrayList<>(), rested = new ArrayList<>();
        long t = SystemClock.uptimeMillis() - 100;
        for (int i = 0; i <= 10; i++) hand.add(at(t, t + i * 10, i == 10, x, from + (to - from) * i / 10f));
        for (int i = 0; i <= 5; i++) rested.add(at(t, t + i * 40, i == 5, x, from + (to - from) * Math.min(i, 4) / 4f));
        float least = Math.max(100, ViewConfiguration.get(rig.app).getScaledMinimumFlingVelocity()), speed = speed(hand);
        android.util.Log.i("AvatarEmu", "the swipe goes " + speed + " px a second, HoverRig's " + speed(rested) + "; asked for: " + least);
        assertTrue("the test's own swipe is too slow: " + speed, -speed > 5 * least && from - to > 5 * 50);
        for (MotionEvent e : hand) InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(e, false);
        sleep(600);
    }

    private static MotionEvent at(long down, long now, boolean last, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, now, now == down ? MotionEvent.ACTION_DOWN : last ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        return e;
    }

    private static float speed(List<MotionEvent> hand) {
        VelocityTracker v = VelocityTracker.obtain();
        for (MotionEvent e : hand) v.addMovement(e);
        v.computeCurrentVelocity(1000);
        float y = v.getYVelocity();
        v.recycle();
        return y;
    }

    private void ways(boolean on) {
        prefs.setPrivacyBlackLongPressEnabled(on);
        prefs.setPrivacyBlackSwipeUpEnabled(on);
    }

    private void black() {
        away();             // one that a step before left standing
        sleep(800);
        rig.app.startActivity(new Intent(rig.app, PrivacyBlackActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the black screen", 8000, BitsOnPhoneTest::isBlack);
        sleep(1200);
    }

    private static boolean isBlack() {
        return main(() -> ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).stream()
                .anyMatch(a -> a instanceof PrivacyBlackActivity));
    }

    @Test public void timesNamesAndPlaces() throws Exception {
        Context c = rig.app;
        long now = System.currentTimeMillis(), m = 60_000, h = 60 * m, d = 24 * h;
        Object[][] ago = {{0L, ""}, {-5L, ""}, {now + h, "Just now"}, {now - 30_000, "Just now"}, {now - m - 500, "1m ago"}, {now - 59 * m - 500, "59m ago"},
                {now - h - 500, "1h ago"}, {now - 23 * h - 500, "23h ago"}, {now - d - 500, "1d ago"}, {now - 6 * d - 500, "6d ago"},
                {now - 7 * d - 500, "1wk ago"}, {now - 15 * d, "2wks ago"}, {now - 30 * d - 500, "1mo ago"}, {now - 70 * d, "2mos ago"},
                {now - 365 * d - 500, "1yr ago"}, {now - 800 * d, "2yrs ago"}};
        for (Object[] a : ago) assertEquals(a[1], Utils.formatTimeAgo((Long) a[0]));
        assertFalse(Utils.isVideoConsideredNew(0));
        assertTrue(Utils.isVideoConsideredNew(now - d + 5000));
        assertFalse(Utils.isVideoConsideredNew(now - d - 5000));
        assertEquals(new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse("20260102_030405").getTime(),
                Utils.parseTimestampFromFilename("FadCam_20260102_030405.mp4"));
        for (String n : new String[]{null, "", "FadCam_.mp4", "FadCam_words.mp4", "FadCam_20260102_030405.jpg", "Camera 2026-01-02 03.04.mp4"}) {
            assertEquals(String.valueOf(n), -1, Utils.parseTimestampFromFilename(n));
        }
        assertEquals(1920 * 1080 * 30 / 8, Utils.estimateBitrate(new Size(1920, 1080), 30));
        assertTrue(Utils.isCodecSupported("video/avc"));
        assertTrue(Utils.isCodecSupported("VIDEO/AVC"));
        assertFalse(Utils.isCodecSupported("video/none"));
        assertEquals(new File("/a/b c.mp4"), Utils.getFileFromSafUriIfPossible(c, Uri.fromFile(new File("/a/b c.mp4"))));
        for (String s : new String[]{"content://a/b", "b"}) assertNull(Utils.getFileFromSafUriIfPossible(c, Uri.parse(s)));
        assertNull(Utils.getFileFromSafUriIfPossible(c, null));
        Utils.scanFileWithMediaStore(null, "x");
        Utils.scanFileWithMediaStore(c, "");
        main(() -> {
            Utils.showQuickToast(c, "word");
            Utils.showQuickToast(c, R.string.done);
            return null;
        });
    }

    @Test public void theRest() {
        Context c = rig.app;
        assertFalse(ServiceUtils.isServiceRunning(c, RecordingService.class));
        List<String> started = new ArrayList<>();
        Context asked = new ContextWrapper(c) {
            @Override public ComponentName startForegroundService(Intent i) {
                started.add("front " + i.getAction());
                return null;
            }

            @Override public ComponentName startService(Intent i) {
                started.add("back " + i.getAction());
                return null;
            }
        };
        String[] front = {Constants.INTENT_ACTION_START_RECORDING, Constants.INTENT_ACTION_START_DUAL_RECORDING,
                Constants.INTENT_ACTION_START_SCREEN_RECORDING, Constants.ACTION_START_SCREEN_RECORDING_FROM_OVERLAY};
        String[] back = {Constants.INTENT_ACTION_STOP_RECORDING, "other", null};
        for (String a : front) ServiceStartPolicy.startRecordingAction(asked, new Intent(a));
        for (String a : back) ServiceStartPolicy.startRecordingAction(asked, new Intent(a));
        for (int i = 0; i < 7; i++) assertEquals(i < 4 ? "front " + front[i] : "back " + back[i - 4], started.get(i));

        prefs.setCustomStorageUri(null);
        StorageInfoCache.StorageInfo i = StorageInfoCache.calculateAndCacheStorageInfo(c, prefs);
        StatFs disk = new StatFs(Environment.getExternalStorageDirectory().getPath());
        assertEquals(disk.getTotalBytes(), i.totalBytes);
        assertEquals(disk.getAvailableBytes(), i.availableBytes, 200e6);
        assertFalse(i.usingCustomStorage);
        assertTrue(i.customIsOnPrimary);
        assertNotNull(StorageInfoCache.getCachedStorageInfo());
        assertEquals(i.availableBytes, StorageInfoCache.getCachedStorageInfo().availableBytes);

        assertFalse(RuntimeCompat.isWatchDevice(c));
        assertFalse(RuntimeCompat.shouldUseWatchUi(c));
        boolean careful = android.os.Build.VERSION.SDK_INT <= 29 || RuntimeCompat.isLowRamDevice(c);
        assertEquals(careful, RuntimeCompat.shouldUseSafeMediaProbe(c));
        assertEquals(careful, RuntimeCompat.shouldUseSafeMotionAnalysis(c));
        assertFalse(DeviceHelper.isSamsung());
        DeviceHelper.logDeviceInfo();
        assertFalse(DeviceHelper.isInternetAvailable(null));

        prefs.sharedPreferences.edit().remove("badge_fr1_test_seen").commit();
        assertTrue(NewFeatureManager.shouldShowBadge(c, "fr1_test"));
        NewFeatureManager.markFeatureAsSeen(c, "fr1_test");
        assertFalse(NewFeatureManager.shouldShowBadge(c, "fr1_test"));
        assertTrue(prefs.sharedPreferences.getBoolean("badge_fr1_test_seen", false));
        prefs.sharedPreferences.edit().remove("badge_fr1_test_seen").commit();
    }

    private static String words(int id) { return main(() -> String.valueOf(((TextView) byId(id)).getText())); }
}
