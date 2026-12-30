package com.fadcam.looks;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.DisplayMetrics;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.library.StoryBoardActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The Story Board's main steps on a real phone (storyboard_hunt's, which needs a throwaway emulator): 300 cards scrolled,
 * Send tapped three times, a turn with a card's sheet open, Undo with a card pinned elsewhere. It makes its own two
 * boards and pictures, all named TEST, and puts only those in the Trash. No setting of the phone is changed.
 */
@RunWith(AndroidJUnit4.class)
public final class StoryBoardPhoneTest {
    private final Look look = new Look("storyboard");
    private final String stamp = "TEST story " + System.currentTimeMillis() % 1_000_000;
    private final List<String> rels = new ArrayList<>();
    private JoyFolder jf;
    private StoryBoard many, five;

    @Test public void theBoard() throws Exception {
        Context app = Look.app();
        jf = JoyFolderHome.open(app);
        org.junit.Assume.assumeTrue("SKIPPED: needs a chosen Joy Creator folder", jf != null);
        SharedPreferences prefs = app.getSharedPreferences("story_board", Context.MODE_PRIVATE);
        String last = prefs.getString("last_board", null);
        ProjectStorage storage = new ProjectStorage(app);
        List<String> before = ids(storage);
        try {
            make();
            look.step("1-three-hundred-cards-scroll", this::scroll);
            look.step("2-send-tapped-three-times", () -> send(storage, before));
            look.step("3-turned-with-a-sheet-open", this::turn);
            look.step("4-undo-leaves-what-was-pinned-elsewhere", this::undo);
        } finally {
            Activity open = Look.resumed();
            if (open != null) { Look.main(open::finish); Look.sleep(2000); }
            for (String id : ids(storage)) {
                if (before.contains(id)) continue;
                FaditorProject p = storage.load(id);
                if (p != null && String.valueOf(p.getName()).startsWith("TEST story")) look.info("removed TEST project: " + storage.delete(id));
                else look.info("a new project without our name was left alone");
            }
            long now = System.currentTimeMillis();
            if (many != null) StoryBoards.delete(jf, many, now);
            if (five != null) StoryBoards.delete(jf, five, now + 1);
            look.info("TEST pictures to Trash: " + StudioMirror.trashFiles(app, rels));
            if (jf.fs.stat(stamp) != null && jf.fs.list(stamp).isEmpty()) jf.fs.delete(stamp);
            prefs.edit().putString("last_board", last).commit();
        }
    }

    private void make() throws Exception {
        jf.fs.mkdirs(stamp);
        for (int i = 1; i <= 40; i++) {
            Bitmap b = Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.HSVToColor(new float[]{i * 9f, .7f, .8f}));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            String rel = stamp + "/TEST tile " + i + ".png";
            jf.fs.writeNew(rel, o.toByteArray());
            rels.add(rel);
        }
        many = StoryBoards.create(jf, stamp + " many", System.currentTimeMillis());
        for (int i = 0; i < 300; i++) {
            if (i % 7 == 0 && i / 7 < 40) StoryBoards.pin(jf, many, rels.get(i / 7));
            else many.addNote("TEST note " + (i + 1), 0);
        }
        StoryBoards.save(jf, many);
        five = StoryBoards.create(jf, stamp + " five", System.currentTimeMillis() + 1);
        for (int i = 0; i < 4; i++) StoryBoards.pin(jf, five, rels.get(i));
        five.addNote("The end", 0);
        StoryBoards.save(jf, five);
    }

    private Activity open(StoryBoard b) throws Exception {
        Activity was = Look.resumed();
        if (was instanceof StoryBoardActivity) { Look.main(was::finish); Look.sleep(1500); }
        Look.app().startActivity(new Intent(Look.app(), StoryBoardActivity.class)
                .putExtra(StoryBoardActivity.EXTRA_BOARD, b.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        card(1, 30_000);
        Look.sleep(3000);
        return Look.resumed();
    }

    private static boolean isCard(View v, int place) {
        return v.getContentDescription() != null && v.getContentDescription().toString().startsWith(place + ". ");
    }

    private View card(int place, long ms) {
        return look.waitFor("card " + place, v -> isCard(v, place), ms);
    }

    private void scroll() throws Exception {
        long from = System.currentTimeMillis();
        open(many);
        look.info("300 cards: first card after " + (System.currentTimeMillis() - from - 3000) + " ms");
        look.shot("300-top");
        DisplayMetrics m = Look.app().getResources().getDisplayMetrics();
        float x = m.widthPixels / 2f, low = m.heightPixels * .8f, high = m.heightPixels * .3f;
        shell("dumpsys gfxinfo " + Look.app().getPackageName() + " reset");
        boolean end = false;
        for (int i = 0; i < 120 && !end; i++) {
            Look.swipe(x, low, x, high, 180);
            Look.sleep(350);
            View[] last = new View[1];
            Look.main(() -> last[0] = Look.first(v -> isCard(v, 300)));
            end = last[0] != null;
        }
        for (String line : shell("dumpsys gfxinfo " + Look.app().getPackageName()).split("\n")) {
            if (line.contains("Total frames") || line.contains("Janky") || line.contains("th percentile")) look.info("scrolling: " + line.trim());
        }
        look.shot("300-end");
        if (!end) throw new AssertionError("card 300 was not reached");
    }

    private void send(ProjectStorage storage, List<String> before) throws Exception {
        open(five);
        View button = look.want(Look.app().getString(R.string.room_send_button), 8000);
        Look.main(() -> { button.performClick(); button.performClick(); button.performClick(); });
        Look.sleep(20_000);
        look.shot("sent");
        int[] studios = new int[1];
        Look.main(() -> {
            for (Stage s : new Stage[]{Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED}) {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s)) {
                    if (a instanceof FaditorEditorActivity) studios[0]++;
                }
            }
        });
        List<String> made = ids(storage);
        made.removeAll(before);
        look.info("Send three times: " + studios[0] + " Studios, " + made.size() + " new projects");
        Activity studio = Look.resumed();
        if (studio instanceof FaditorEditorActivity) Look.main(studio::finish);
        Look.sleep(3000);
        if (studios[0] != 1 || made.size() != 1) throw new AssertionError(studios[0] + " Studios, " + made.size() + " projects");
    }

    private void turn() throws Exception {
        Activity a = open(five);
        look.tap(card(2, 8000));
        look.wantPart("Take off the board", 8000);
        look.shot("sheet-upright");
        // this screen only turns: the phone's rotation setting is not touched
        Look.main(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        Look.sleep(5000);
        look.shot("sheet-turned");
        View[] still = new View[1];
        Look.main(() -> still[0] = Look.first(v -> Look.says(v, "Take off the board", false) || Look.says(v, "Edit this card", false)));
        Look.main(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        Look.sleep(4000);
        look.shot("turned-back");
        Look.back();
        if (still[0] == null) throw new AssertionError("the sheet did not stay open when turned");
    }

    private void undo() throws Exception {
        open(five);
        look.tap(card(1, 8000));
        look.tap(look.wantPart("Take off the board", 8000));
        View button = look.want(Look.app().getString(R.string.storyboard_undo), 5000);
        Look.sleep(1200);                                  // the change is saved
        StoryBoard elsewhere = StoryBoards.find(StoryBoards.load(jf), five.id);
        elsewhere.addNote("Pinned elsewhere", 0);
        StoryBoards.save(jf, elsewhere);
        look.tap(button);
        Look.sleep(3000);
        look.shot("undo-after-pinned-elsewhere");
        StoryBoard now = StoryBoards.find(StoryBoards.load(jf), five.id);
        boolean back = now.isPinned(rels.get(0)), kept = false;
        for (StoryBoard.Card c : now.cards()) if ("Pinned elsewhere".equals(c.note)) kept = true;
        look.info("after Undo the file holds " + now.cards().size() + " cards; taken-off card back " + back + ", pinned elsewhere kept " + kept);
        if (!back || !kept) throw new AssertionError("card back " + back + ", pinned elsewhere kept " + kept);
    }

    private static List<String> ids(ProjectStorage storage) {
        List<String> out = new ArrayList<>();
        for (ProjectStorage.ProjectSummary s : storage.listProjects()) out.add(s.id);
        return out;
    }

    private static String shell(String cmd) throws Exception {
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(Look.ins().getUiAutomation().executeShellCommand(cmd))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
