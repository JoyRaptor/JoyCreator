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
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadataRetriever;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.livepage.ScreenPageFragment;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The screen recorder's page: the size, the black bars and the way up it shows are those of the recording made next. */
@RunWith(AndroidJUnit4.class)
public class ScreenPageTest extends HoverCase {

    private final Set<File> before = new HashSet<>();
    private final List<String> wrong = new ArrayList<>();
    private SharedPreferencesManager prefs;

    @Override boolean fan() { return true; }

    @Override void before() {
        prefs = SharedPreferencesManager.getInstance(rig.app);
        prefs.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        plain();
        CameraRoomCase.picker(false);       // no folder question over the page
    }

    private void plain() {
        prefs.setScreenRecordingResolution(1920, 1080);
        prefs.setScreenRecordingOrientation("auto");
        prefs.setScreenRecordingBitrate(0);
        prefs.setScreenRecordingFrameRate(30);
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, "badge_fadcam").commit();
    }

    @After public void tidy() {
        if (rig == null || prefs == null) return;
        plain();
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, "no_watermark").commit();
        for (File f : mine()) f.delete();
        CameraRoomCase.picker(true);
    }

    @Test public void whatIsShownIsSaved() throws Exception {
        page();
        rig.shot("screen_1_open");
        for (int id : new int[]{R.id.screen_page_rate, R.id.screen_page_detail, R.id.screen_page_way, R.id.screen_page_sound,
                R.id.screen_page_fan, R.id.screen_page_ready}) {
            open(id);
            assertTrue(PageTouch.name(id) + " has choices", PageTouch.chips().size() > 1);
            rig.shot("screen_2_" + PageTouch.name(id));
        }
        open(R.id.screen_page_detail);
        chip("16 Mbps");
        until("detail is kept", 3000, () -> prefs.getScreenRecordingBitrate() == 16_000_000);
        chip("Auto");
        until("and auto", 3000, () -> prefs.getScreenRecordingBitrate() == 0);

        film("full_hd", R.id.screen_page_quality, "Full HD");
        film("half", R.id.screen_page_quality, "½");
        film("sideways", R.id.screen_page_way, "Sideways");
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    private void page() {
        rig.floorAside(true);
        rig.app.startActivity(new Intent(rig.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(4000);
        main(() -> {
            OverlayNavUtil.show(CameraRoomCase.activity(), new ScreenPageFragment(), "ScreenPageFragment");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.screen_page_quality)));
        sleep(1500);
    }

    private void film(String what, int setting, String choice) throws Exception {
        if (!shown(byId(R.id.screen_page))) page();
        open(setting);
        chip(choice);
        sleep(1200);
        rig.shot("screen_3_" + what);
        String said = main(() -> ((TextView) byId(R.id.screen_page_said)).getText().toString());
        Bitmap seen = main(() -> {
            View v = byId(R.id.screen_page_picture);
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        });
        tap(byId(R.id.livepage_back));
        until("it closes", 6000, () -> !shown(byId(R.id.screen_page)));
        sleep(800);
        before.clear();
        walk(before);
        rig.press(C.RECORD);
        until("recording", 20_000, () -> prefs.isScreenRecordingInProgress());
        sleep(6000);
        Bitmap screen = HoverRig.screen();
        rig.press(C.STOP);
        until("the take is saved", 25_000, () -> !prefs.isScreenRecordingInProgress() && !mine().isEmpty());
        sleep(5000);
        assertEquals("one take", 1, mine().size());
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(mine().iterator().next().getAbsolutePath());
        Bitmap saved = r.getFrameAtTime(4_000_000L, MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        PageTouch.save(rig.app.getFilesDir(), "screen_" + what + "_shown", seen);
        PageTouch.save(rig.app.getFilesDir(), "screen_" + what + "_saved", saved);
        String is = saved.getWidth() + " × " + saved.getHeight();
        Log.i("ScreenPage", what + ": the page says " + said + ", the film is " + is + ", the screen " + screen.getWidth() + "x" + screen.getHeight());
        if (!said.startsWith(is)) wrong.add(what + ": the page says " + said + ", the film is " + is);
        boolean bars = said.contains("black");
        float film = saved.getWidth() / (float) saved.getHeight(), phone = screen.getWidth() / (float) screen.getHeight();
        boolean sides = film > phone;
        boolean black = sides ? black(saved, 2, saved.getHeight() / 2) : black(saved, saved.getWidth() / 2, 2);
        if (bars != black) wrong.add(what + ": the page says " + said + ", black there in the film: " + black);
        for (File f : mine()) f.delete();
    }

    private static boolean black(Bitmap b, int x, int y) {
        int c = b.getPixel(x, y);
        return (c >> 16 & 255) + (c >> 8 & 255) + (c & 255) < 24;
    }

    private Set<File> mine() {
        Set<File> now = new HashSet<>();
        walk(now);
        now.removeAll(before);
        return now;
    }

    private void walk(Set<File> out) {
        CameraRoomCase.walk(rig.app.getExternalFilesDir(null), out);
        CameraRoomCase.walk(rig.app.getFilesDir(), out);
    }
}
