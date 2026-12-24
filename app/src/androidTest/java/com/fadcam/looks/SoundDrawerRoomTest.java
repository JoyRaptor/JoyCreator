package com.fadcam.looks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sound.SoundDesk;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The sound drawer over a project of sounds only, where the close-up of the sound stands in the picture's place: no two
 * layers of controls on top of each other (12-24), and the play button stays free (owner, 2026-10-16). Nothing is played.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundDrawerRoomTest {
    private String project;
    private File wav;
    private FaditorEditorActivity a;

    @After public void back() {
        if (project != null) new ProjectStorage(Look.app()).delete(project);
        if (wav != null) wav.delete();
    }

    @Test public void upright() throws Exception { look("upright", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); }

    @Test public void onItsSide() throws Exception { look("side", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); }

    private void look(String name, int turn) throws Exception {
        SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, make().getId()))) {
            sc.onActivity(x -> x.setRequestedOrientation(turn));
            Look.sleep(7000);
            sc.onActivity(x -> a = x);
            boolean[] upright = new boolean[1];
            Look.main(() -> upright[0] = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT);
            assertEquals("turned", turn == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, upright[0]);
            View close = ((SoundDesk) Look.get(a, "soundDesk")).closeUp();
            Look.main(() -> ((SoundDesk) Look.get(a, "soundDesk")).show(true));
            Look.sleep(1200);
            int buttons = shown(close).size();
            shot(name + "_1_before");
            assertTrue("the close-up is there to begin with (" + buttons + " buttons)", buttons >= 5);
            StringBuilder wrong = new StringBuilder();
            for (int tab : new int[]{R.string.aud1_tab_sound, R.string.drawer_tab_effects}) {
                Look.main(() -> { if (drawer() != null && drawer().isShowing()) drawer().hide(); });
                Look.sleep(1200);
                Look.call(a, "showAudioDrawer", clip());
                Look.sleep(1500);
                Look.main(() -> drawer().showTabTitled(Look.app().getString(tab)));
                Look.sleep(1800);
                String what = Look.app().getString(tab);
                shot(name + "_2_" + what);
                Rect over = Look.placeNow(drawer());
                for (View b : shown(close)) if (Rect.intersects(over, Look.placeNow(b))) wrong.append(what).append(": '").append(words(b)).append("' shows through; ");
                if (drawer().side() == 0) {
                    int floor = Look.placeNow(a.findViewById(R.id.timeline_grab_bar)).top;
                    if (turn == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT && over.bottom > floor + 2)
                        wrong.append(what).append(": ").append(over.bottom - floor).append(" px over the play bar; ");
                }
                if (Rect.intersects(over, Look.placeNow((View) Look.get(a, "btnPlayPause")))) wrong.append(what).append(": over the play button; ");
                if (turn == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE && Rect.intersects(over, Look.placeNow(a.findViewById(R.id.faditor_tools_overlay)))) wrong.append(what).append(": over the tools; ");
                float dp = over.height() / Look.app().getResources().getDisplayMetrics().density;
                if (dp < 190) wrong.append(what).append(": only ").append(Math.round(dp)).append(" dp high; ");
                if (turn == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE && shown(close).size() != buttons) wrong.append(what).append(": the small window went blank; ");
            }
            Look.main(() -> drawer().hide());
            Look.sleep(1500);
            shot(name + "_3_after");
            assertEquals("", wrong.toString());
            assertEquals("its buttons are back once the drawer is gone", buttons, shown(close).size());
        } finally {
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
    }

    private ObjectDrawer drawer() { return (ObjectDrawer) Look.get(a, "objectDrawer"); }

    private AudioClip clip() { return ((FaditorProject) Look.get(a, "project")).getTimeline().getAudioClips().get(0); }

    /** Everything in it that can be tapped and is seen. */
    private static List<View> shown(View in) {
        List<View> all = new ArrayList<>();
        Look.main(() -> walk(in, all));
        return all;
    }

    private static void walk(View v, List<View> to) {
        if (!v.isShown()) return;
        if (v.hasOnClickListeners()) to.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), to);
    }

    private static String words(View v) { return v instanceof android.widget.TextView ? String.valueOf(((android.widget.TextView) v).getText()) : String.valueOf(v.getContentDescription()); }

    private static void shot(String name) throws Exception {
        File dir = new File(Look.app().getFilesDir(), "avatar-emu/sounddrawer");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Bitmap b = Look.ins().getUiAutomation().takeScreenshot();
        if (b != null) try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    private FaditorProject make() throws Exception {
        int rate = 16_000, n = rate * 10;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) (9000 * Math.sin(i * 0.06) * Math.abs(Math.sin(i / 4000.0))));
        wav = new File(Look.app().getCacheDir(), "TEST_drawer_room.wav");
        Files.write(wav.toPath(), b.array());
        FaditorProject p = new FaditorProject("TEST sound drawer room");
        AudioClip c = new AudioClip(Uri.fromFile(wav), 10_000);
        c.setLabel("voice");
        c.setLayerId("v");
        Transcript t = new Transcript();
        String[] said = {"this", "is", "a", "TEST", "of", "the", "drawer"};
        for (int i = 0; i < said.length; i++) t.words.add(new TranscriptWord(said[i], 300 + i * 900L, 800 + i * 900L));
        c.addTranscript(new NamedTranscript("TEST", "test", t));
        p.getTimeline().addAudioClip(c, false);
        project = p.getId();
        assertTrue("saved", new ProjectStorage(Look.app()).save(p));
        return p;
    }
}
