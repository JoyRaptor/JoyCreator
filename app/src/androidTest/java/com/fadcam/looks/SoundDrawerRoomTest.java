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

    /** A title's low drawer with the keyboard up, then each of its tabs: open and left alone, nothing is laid out again and again. */
    @Test public void titleLiesStill() throws Exception {
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, make(true).getId()))) {
            sc.onActivity(x -> x.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            Look.sleep(7000);
            sc.onActivity(x -> a = x);
            Look.call(a, "showTextOverlayEditor", ((FaditorProject) Look.get(a, "project")).getTimeline().getTextOverlays().get(0), true);
            Look.sleep(3000);
            StringBuilder wrong = new StringBuilder(still("typing"));
            shot("title_1_typing");
            for (int i = 1; i < 4; i++) {
                View tab = ((ViewGroup) Look.get(drawer(), "tabRow")).getChildAt(i);
                Look.tapAt(Look.placeNow(tab).centerX(), Look.placeNow(tab).centerY());
                Look.sleep(1800);
                int at = i;
                boolean[] there = new boolean[1];
                Look.main(() -> there[0] = drawer().activeTabIndex() == at);
                if (!there[0]) wrong.append("tab ").append(i).append(" did not open; ");
                wrong.append(still("tab " + i));
                shot("title_2_tab" + i);
            }
            assertEquals("", wrong.toString());
        }
    }

    /** Two seconds with no hand on it. */
    private String still(String what) throws Exception {
        int[] times = new int[1];
        View.OnLayoutChangeListener count = (v, l, t, r, b, ol, ot, or, ob) -> times[0]++;
        Look.main(() -> drawer().addOnLayoutChangeListener(count));
        Look.sleep(2000);
        Look.main(() -> drawer().removeOnLayoutChangeListener(count));
        android.util.Log.i("SoundDrawerRoom", what + ": laid out " + times[0] + " times in 2 s");
        return times[0] > 5 ? what + ": laid out " + times[0] + " times in 2 s with nothing touched; " : "";
    }

    private void look(String name, int turn) throws Exception {
        SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, make(false).getId()))) {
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
                wrong.append(still(what));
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
            if (turn == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) wrong.append(useful(name));
            Look.main(() -> drawer().hide());
            Look.sleep(1500);
            shot(name + "_3_after");
            assertEquals("", wrong.toString());
            assertEquals("its buttons are back once the drawer is gone", buttons, shown(close).size());
        } finally {
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
        }
    }

    /**
     * What a low drawer gives its tab (Effects is open). A finger's drag in it leaves 135 dp for the rows, the tabs and the close
     * button stay in reach, MORE brings the end, and a tap folds it to a strip instead of an empty box.
     */
    private String useful(String name) throws Exception {
        StringBuilder wrong = new StringBuilder();
        float d = Look.app().getResources().getDisplayMetrics().density;
        android.widget.ScrollView[] body = new android.widget.ScrollView[1];
        Look.main(() -> body[0] = (android.widget.ScrollView) Look.get(drawer(), "bodyScroll"));
        if (Look.placeNow(drawer()).height() / d > 280) return "";     // a tall one has the room anyway
        Rect b = Look.placeNow(drawer());
        int x = b.left + b.width() / 3;
        View[] x2 = new View[1];
        Look.main(() -> x2[0] = Look.firstIn(drawer(), v -> v.isShown() && Look.app().getString(R.string.universal_close).contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())));
        Rect corner = x2[0] == null ? null : Look.placeNow(x2[0]);
        if (corner == null || corner.top > b.top + 4 * d || corner.right < b.right - 6 * d) wrong.append("the close button is not in the top corner; ");
        else if (Rect.intersects(corner, Look.placeNow((View) Look.get(drawer(), "iconRow")))) wrong.append("the close button lies on the name line's buttons; ");
        Look.swipe(x, b.bottom - 40 * d, x, b.bottom - 110 * d, 600);
        Look.sleep(1200);
        shot(name + "_4_scrolled");
        View tabs = (View) Look.get(drawer(), "tabLine"), host = (View) Look.get(drawer(), "contentHost"), grip = (View) ((View) Look.get(drawer(), "moreHint")).getParent();
        float rows = (Look.placeNow(grip).top - Look.placeNow(tabs).bottom) / d;
        if (rows < 135) wrong.append("only ").append(Math.round(rows)).append(" dp for the rows; ");
        if (Look.placeNow(tabs).top < b.top - 1) wrong.append("the tabs went off the top; ");
        if (x2[0] == null || !x2[0].isShown() || !corner.equals(Look.placeNow(x2[0]))) wrong.append("the close button moved; ");
        for (View line : new View[]{(View) Look.get(drawer(), "tabScroll"), (View) Look.get(drawer(), "placeLine")})
            if (line.isShown() && x2[0] != null && Rect.intersects(corner, Look.placeNow(line))) wrong.append("the close button lies on the tab line's buttons; ");
        for (int i = 0; i < 14; i++) {
            boolean[] more = new boolean[1];
            Look.main(() -> more[0] = body[0].canScrollVertically(1));
            if (!more[0]) break;
            if (i == 13) wrong.append("MORE never came to the end; ");
            Look.tapAt(Look.placeNow(grip).centerX(), Look.placeNow(grip).centerY());
            Look.sleep(700);
        }
        shot(name + "_5_end");
        View[] last = new View[1];
        Look.main(() -> last[0] = body[0].getChildAt(0));
        if (Look.placeNow(last[0]).bottom > Look.placeNow(grip).top + 2) wrong.append("the last row lies under the grip; ");
        // The first tab by a finger, scrolled as it is; and a tap on the tab that is open folds the drawer.
        View strip = ((ViewGroup) Look.get(drawer(), "tabRow")).getChildAt(0);
        Look.tapAt(Look.placeNow(strip).centerX(), Look.placeNow(strip).centerY());
        Look.sleep(1200);
        shot(name + "_6_first_tab");
        if (Look.placeNow(grip).bottom > b.bottom + 1) wrong.append("MORE is cut by the edge; ");
        int[] tab = new int[1];
        Look.main(() -> tab[0] = drawer().activeTabIndex());
        if (tab[0] != 0) wrong.append("a tap on the first tab did not open it; ");
        Look.tapAt(Look.placeNow(strip).centerX(), Look.placeNow(strip).centerY());
        Look.sleep(900);
        shot(name + "_7_folded");
        if (Look.placeNow(drawer()).height() / d > 130) wrong.append("folded it still covers ").append(Math.round(Look.placeNow(drawer()).height() / d)).append(" dp; ");
        if (host.isShown()) wrong.append("it did not fold; ");
        Look.tapAt(corner.exactCenterX(), corner.exactCenterY());
        Look.sleep(900);
        boolean[] open = new boolean[1];
        Look.main(() -> open[0] = drawer().isShowing());
        if (open[0]) wrong.append("the close button did not close it; ");
        return wrong.toString();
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

    private FaditorProject make(boolean title) throws Exception {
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
        if (title) p.getTimeline().addTextOverlay(new com.fadcam.ui.faditor.model.TextOverlayItem("HELLO", 0xFFFFFFFF, 0.5f, 0.3f, 0.1f, 0f));
        project = p.getId();
        assertTrue("saved", new ProjectStorage(Look.app()).save(p));
        return p;
    }
}
