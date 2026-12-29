package com.fadcam.looks;

import static com.fadcam.looks.Look.main;
import static com.fadcam.looks.Look.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.puppet.PuppetPalette;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.tools.BlendPickerPopover;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.tools.PivotNineView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-4b (audit fixes 6-8), the Note 9 look that was left: the pivot popover, the puppet chip and tool ink, the Audio
 * tab's rows and the Puppet tab, each opened on a TEST project and photographed, with the blend popover (already
 * proven) beside them for comparison. Silent: nothing is played. The project goes to the app's Trash at the end.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSheetsLookTest {
    private static final String VIOLET = "TEST violet";
    private static final String AMBER = "TEST amber";

    private Look look;
    private ProjectStorage storage;
    private String projectId;
    private ActivityScenario<FaditorEditorActivity> editor;
    private FaditorEditorActivity a;
    private SharedPreferences ui;
    private boolean hadCoach;
    private boolean coached;
    private AudioManager audio;
    private int volume = -1;

    @Before public void quietAndRemember() {
        look = new Look("studio-sheets");
        storage = new ProjectStorage(Look.app());
        audio = (AudioManager) Look.app().getSystemService(Context.AUDIO_SERVICE);
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        hadCoach = ui.contains("coachmark_item_gestures_shown");
        coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();   // its card covers the timeline
    }

    @After public void putEverythingBack() {
        try {
            if (editor != null) {
                try { editor.close(); } catch (Throwable t) { look.info("the editor did not close cleanly: " + t); }
                editor = null;
                sleep(2000);   // a save on the way out must land before the project is removed
            }
            if (projectId != null) storage.delete(projectId);
        } finally {
            SharedPreferences.Editor e = ui.edit();
            if (hadCoach) e.putBoolean("coachmark_item_gestures_shown", coached);
            else e.remove("coachmark_item_gestures_shown");
            e.commit();
            if (volume >= 0) audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        }
    }

    @Test public void theSheetsLeftFromStu4bArePictured() throws Exception {
        seed();
        open();

        look.step("pivot-popover", () -> {
            TextOverlayItem plain = picture(1);
            Look.call(a, "showImageOverlayDrawer", plain);
            sleep(1500);
            main(() -> drawer().selectTab(0));   // the Image tab holds the pivot button
            sleep(800);
            View pivot = look.waitFor("the pivot button", v -> v instanceof PivotNineView, 6000);
            main(() -> pivot.performClick());
            sleep(1200);
            String title = Look.app().getString(R.string.lane_a_pivot_title);
            View heading = look.waitFor("the pivot popover's title",
                    v -> v instanceof TextView && title.contentEquals(((TextView) v).getText()), 5000);
            look.shot("pivot-popover");
            assertSheetFace((TextView) heading);
            Look.back();
        });

        look.step("puppet-tab", () -> {
            Look.call(a, "showImageOverlayDrawer", picture(0));
            sleep(2000);
            String[] title = new String[1];
            main(() -> title[0] = drawer().currentTabTitle());
            assertEquals("a rigged picture opens on the Puppet tab",
                    Look.app().getString(R.string.drawer_tab_puppet), title[0]);
            tool(R.string.lane_b_puppet_tool_grab, true);
            int[] others = { R.string.lane_b_puppet_tool_pin, R.string.lane_b_puppet_tool_stiff,
                    R.string.lane_b_puppet_tool_dangle, R.string.lane_b_puppet_tool_free,
                    R.string.lane_b_puppet_tool_bone };
            for (int label : others) tool(label, false);
            look.shot("puppet-tab");
            look.tree("puppet-tab");
        });

        look.step("puppet-chip-ink", () -> {
            View violet = described(Look.app().getString(R.string.lane_b_puppet_chip_on, VIOLET));
            look.shot("puppet-chip-violet");
            // Violet is where dark ink read about 2:1: the chosen pin's name is now light.
            assertEquals("the chip's ink is the kit's pick for violet",
                    ObjectDrawer.Kit.inkOn(PuppetPalette.FREE), inkOf(violet, 0));
            assertEquals("light ink on the violet chip", Studio.DRAWER_INK, inkOf(violet, 0));
        });

        look.step("puppet-tool-ink", () -> {
            View free = tool(R.string.lane_b_puppet_tool_free, false);
            main(() -> free.performClick());   // arms the tool; the picture itself is never touched
            sleep(1200);
            View armed = tool(R.string.lane_b_puppet_tool_free, true);
            look.shot("puppet-tool-free-armed");
            assertEquals("light ink on the armed violet tool", Studio.DRAWER_INK, inkOf(armed, 1));
            View grab = tool(R.string.lane_b_puppet_tool_grab, false);
            main(() -> grab.performClick());
            sleep(500);
        });

        look.step("audio-tab-rows", () -> {
            AtomicReference<AudioClip> clip = new AtomicReference<>();
            main(() -> clip.set(project().getTimeline().getAudioClips().get(0)));
            Look.call(a, "showAudioDrawer", clip.get());
            sleep(2000);
            String[] title = new String[1];
            main(() -> title[0] = drawer().currentTabTitle());
            assertEquals("the sound opens on its Sound tab",
                    Look.app().getString(R.string.aud1_tab_sound), title[0]);
            View chip = look.want(Look.app().getString(R.string.aud1_channel_both_hover), 5000);
            View flat = look.want(Look.app().getString(R.string.lane_b_audio_env_flat), 5000);
            look.shot("audio-tab");
            main(() -> flat.requestRectangleOnScreen(new Rect(0, 0, flat.getWidth(), flat.getHeight()), true));
            sleep(800);
            look.shot("audio-tab-rows");
            look.tree("audio-tab-rows");
            assertDrawerRow((View) chip.getParent(), "the channel chips");
            assertDrawerRow((View) flat.getParent(), "the envelope line");
        });

        // The comparison: the already proven popover of the same family.
        look.step("blend-popover-for-comparison", () -> {
            main(() -> BlendPickerPopover.showCentered(a.getWindow().getDecorView(), "normal", mode -> { }));
            sleep(1500);
            String title = Look.app().getString(R.string.faditor_blend_title);
            // the drawer behind has a "Blend mode" tab too: the popover's window is newest, so it is found first
            View heading = look.waitFor("the blend popover's title",
                    v -> v instanceof TextView && title.contentEquals(((TextView) v).getText()), 5000);
            look.shot("blend-popover");
            assertSheetFace((TextView) heading);
            Look.back();
        });

        assertEquals("steps that failed (see OwedLook in logcat)", 0, look.failures());
    }

    // ── checks ──────────────────────────────────────────────────────────

    /** The popover wears the sheet family's face: PANEL, 20dp corners, the sheet title size. */
    private void assertSheetFace(TextView title) {
        DisplayMetrics dm = Look.app().getResources().getDisplayMetrics();
        main(() -> {
            View sheet = (View) title.getParent();
            assertTrue("the sheet has its own drawn face", sheet.getBackground() instanceof GradientDrawable);
            GradientDrawable face = (GradientDrawable) sheet.getBackground();
            assertTrue("the sheet has a colour", face.getColor() != null);
            assertEquals("the sheet is PANEL", Studio.PANEL, face.getColor().getDefaultColor());
            assertEquals("20dp corners", SheetKit.SHEET_RADIUS_DP * dm.density, face.getCornerRadius(), 1f);
            assertEquals("the sheet title size",
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SheetKit.TITLE_SP, dm),
                    title.getTextSize(), 1f);
        });
    }

    /** The drawer's own row: at least 46dp, centred (audit fix 8). */
    private void assertDrawerRow(View row, String what) {
        float d = Look.app().getResources().getDisplayMetrics().density;
        main(() -> {
            assertTrue(what + " sit in a row", row instanceof LinearLayout);
            assertEquals(what + " row's least height is 46dp", Math.round(46 * d), row.getMinimumHeight());
            assertEquals(what + " row is centred", Gravity.CENTER_VERTICAL,
                    ((LinearLayout) row).getGravity() & Gravity.VERTICAL_GRAVITY_MASK);
        });
    }

    /** A puppet tool cell by its spoken name ("Free tool" or "Free tool, in use"). */
    private View tool(int label, boolean inUse) {
        Context app = Look.app();
        return described(app.getString(inUse ? R.string.lane_b_puppet_tool_on : R.string.lane_b_puppet_tool,
                app.getString(label)));
    }

    private View described(String name) {
        return look.waitFor("'" + name + "'",
                v -> v.getContentDescription() != null && name.contentEquals(v.getContentDescription()), 5000);
    }

    private static int inkOf(View cell, int child) {
        int[] c = new int[1];
        main(() -> c[0] = ((TextView) ((LinearLayout) cell).getChildAt(child)).getCurrentTextColor());
        return c[0];
    }

    // ── the editor and its project ──────────────────────────────────────

    private FaditorProject project() { return (FaditorProject) Look.get(a, "project"); }

    private ObjectDrawer drawer() { return (ObjectDrawer) Look.get(a, "objectDrawer"); }

    private TextOverlayItem picture(int index) {
        AtomicReference<TextOverlayItem> it = new AtomicReference<>();
        main(() -> it.set(project().getTimeline().getTextOverlays().get(index)));
        return it.get();
    }

    private void open() {
        Intent it = new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, projectId);
        editor = ActivityScenario.launch(it);
        AtomicReference<FaditorEditorActivity> ref = new AtomicReference<>();
        editor.onActivity(ref::set);
        a = ref.get();
        sleep(5000);
        // an earlier crash's "Send this crash report?" card stays over the editor: "Not now", never "Send"
        main(() -> {
            View later = Look.first(v -> Look.says(v, "Not now", true));
            if (later != null) { later.performClick(); look.info("a crash-report card was waiting; answered Not now"); }
        });
        sleep(800);
    }

    /** A short film, a picture with a violet and an amber pin, a plain picture, and a silent sound. */
    private void seed() throws Exception {
        FaditorProject p = new FaditorProject("TEST owed sheets");
        projectId = p.getId();
        File dir = storage.projectDir(projectId);
        dir.mkdirs();

        File film = new File(dir, "TEST_film.mp4");
        MotionFootageTransitionTest.film(film);
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(1900);
        p.getTimeline().addClip(c);

        File png = new File(dir, "TEST_picture.png");
        Bitmap b = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF777777);
        try (OutputStream o = new FileOutputStream(png)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }

        TextOverlayItem rigged = TextOverlayItem.createImage(Uri.fromFile(png).toString(), 0.5f, 0.6f, 0.4f);
        rigged.setLayerId("TEST-rigged");
        rigged.setTimeRange(0, 1900);
        PuppetRig rig = rigged.getOrCreatePuppet();
        rig.renamePin(rig.addPin(PuppetPin.Type.FREE, 0.3f, 0.3f), VIOLET);   // first pin: the one the tab selects
        rig.renamePin(rig.addPin(PuppetPin.Type.PIN, 0.7f, 0.7f), AMBER);
        p.getTimeline().addTextOverlay(rigged);

        TextOverlayItem plain = TextOverlayItem.createImage(Uri.fromFile(png).toString(), 0.5f, 0.3f, 0.3f);
        plain.setLayerId("TEST-plain");
        plain.setTimeRange(0, 1900);
        p.getTimeline().addTextOverlay(plain);

        File wav = new File(dir, "TEST_silence.wav");
        silence(wav, 2);
        p.getTimeline().addAudioClip(new AudioClip(Uri.fromFile(wav), 2000));

        assertTrue("the TEST project saves", storage.save(p));
    }

    /** Silent 16-bit mono WAV. */
    private static void silence(File out, int seconds) throws Exception {
        int rate = 8000, data = rate * seconds * 2;
        ByteBuffer w = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
        w.put("RIFF".getBytes("US-ASCII")).putInt(36 + data).put("WAVEfmt ".getBytes("US-ASCII"));
        w.putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16);
        w.put("data".getBytes("US-ASCII")).putInt(data);
        try (OutputStream o = new FileOutputStream(out)) { o.write(w.array()); }
    }
}
