package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.view.TextureView;
import android.view.View;
import android.widget.EditText;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.vislab.room.VisLabSession;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * LIB-indexrace (12-31): a film exported into the Joy Creator folder while MusicScape saves a look again and again. The export
 * runs in a process of its own; both used to write the folder's list, one save failed and the list could be gone. Afterwards the
 * list is there and holds both. The meetings themselves are forced one by one in {@code run-exportinplace.sh}
 * (TwoProcessesTest); this is the real app doing it.
 */
@RunWith(AndroidJUnit4.class)
public final class ExportBesideLookTest {
    private static final String LOOK = "test-beside-film";
    /** How long the buttons under a finished film may take, from "Export complete" on. */
    private static final long BUTTONS_MS = 10_000;

    @Test public void theListHoldsBoth() throws Exception {
        SoundWalkRig w = new SoundWalkRig("beside");
        StringBuilder said = new StringBuilder();
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(w.app, w.out, said);
        w.say("INFO  " + said.toString().replace('\n', ' '));

        w.step("the processes of the app as it was built", () -> {
            TreeSet<String> others = new TreeSet<>();
            PackageInfo p = w.app.getPackageManager().getPackageInfo(w.app.getPackageName(), PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                    | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS | PackageManager.MATCH_DISABLED_COMPONENTS);
            int n = 0;
            for (ComponentInfo[] some : new ComponentInfo[][]{p.activities, p.services, p.receivers, p.providers}) {
                if (some == null) continue;
                for (ComponentInfo c : some) {
                    n++;
                    if (!w.app.getPackageName().equals(c.processName)) others.add(c.processName + " (" + c.name + ")");
                }
            }
            w.say("INFO  " + n + " parts, not in the app's own process: " + others);
            w.check(others.size() == 1 && others.first().startsWith(w.app.getPackageName() + ":export "), "only the export has a process of its own: " + others);
            w.check(!JoyFolderHome.guest && !JoyFolderHome.open(w.app).isGuest(), "the app itself opens the folder as its own");
        });

        VisLabSession looks = VisLabSession.get(w.app);
        EdgeChecks.folderDone();
        w.open(w.project());
        Emu.shell("logcat -G 16M"); Emu.shell("logcat -c");
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicInteger saves = new AtomicInteger();
        AtomicReference<Throwable> broke = new AtomicReference<>();
        String[] film = {null};
        w.step("a film exported while the look is saved", () -> {
            Thread saver = new Thread(() -> {
                try {
                    while (on.get()) {
                        VisLabSession.ApplyResult r = looks.apply(MusicScapeImpatientTest.look(LOOK, String.format("#%06x", 0x203040 + saves.get())), "test");
                        if (!r.ok) throw new AssertionError(String.valueOf(r.warnings));
                        looks.flush();
                        EdgeChecks.folderDone();   // one save after the other, none waiting in a heap
                        saves.incrementAndGet();
                    }
                } catch (Throwable t) {
                    broke.set(t);
                }
            }, "saves-a-look");
            saver.start();
            int before;
            try {
                before = saves.get();
                film[0] = "TEST_walk_beside_film.mp4";
                export(w, "TEST_walk_beside_film");
            } finally {
                on.set(false);
                saver.join(400_000);
            }
            w.check(broke.get() == null, "MusicScape's saves: " + broke.get());
            w.check(saves.get() - before >= 3, "the look was saved while the film was made: " + (saves.get() - before) + " times");
        });

        w.step("Watch opens the film", () -> watch(w, film[0]));

        w.step("the folder's list on the disk", () -> {
            EdgeChecks.folderDone();
            JoyFolder jf = JoyFolderHome.open(w.app);
            byte[] raw = jf.readAll(JoyFolder.HIDDEN + "/index.json");
            w.check(raw != null && raw.length > 0, "index.json is there");
            try (FileOutputStream o = new FileOutputStream(new File(w.out, "index.json"))) { o.write(raw); }
            JsonArray items = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("items");
            w.say("INFO  " + items.size() + " files on the list");
            JoyFs.Entry there = jf.fs.stat(film[0]);   // (this folder keeps its films at the top)
            w.check(there != null && there.size > 0, "the film is there: " + (there == null ? "no file" : there.size + " bytes"));
            JsonObject look = null, made = null;
            for (JsonElement e : items) {
                String path = e.getAsJsonObject().get("path").getAsString();
                if (Placement.nameOf(path).equals(LOOK + ".vis.json")) look = e.getAsJsonObject();
                if (Placement.nameOf(path).equals(film[0])) made = e.getAsJsonObject();
            }
            w.check(look != null, "it holds the look: " + look);
            w.check(made != null, "it holds the film: " + made);
            w.check(made != null && made.has("origin") && "export".equals(made.get("origin").getAsString()), "the film is listed as an export");
            FolderIndex.Item known = made == null ? null : jf.index.get(made.get("path").getAsString());
            w.check(known != null && "export".equals(known.origin), "and the running app knows it as one");
            StringBuilder left = new StringBuilder();
            for (JoyFs.Entry e : jf.fs.list(JoyFolder.HIDDEN)) if (e.name.endsWith(".joytmp") || e.name.endsWith(".joyold")) left.append(e.name).append(' ');
            w.check(left.length() == 0, "no half write is left: " + left);
            String[] notes = new File(w.app.getNoBackupFilesDir(), "folder-arrivals").list();
            w.check(notes != null && notes.length == 0, "the export left a note, and the app has taken it in: " + (notes == null ? "no notes were ever kept" : notes.length + " left"));
        });

        w.step("what the two processes said", () -> {
            String log = Emu.shell("logcat -d -v brief");
            try (FileOutputStream o = new FileOutputStream(new File(w.out, "logcat.txt"))) { o.write(log.getBytes(StandardCharsets.UTF_8)); }
            String me = String.valueOf(android.os.Process.myPid());
            int guests = 0, mine = 0;
            StringBuilder bad = new StringBuilder();
            for (String line : log.split("\n")) {
                if (line.contains("opened as a guest")) {
                    if (line.replace(" ", "").contains("(" + me + ")")) mine++;
                    else guests++;
                }
                if (line.contains("Couldn't save the folder index") || line.contains("joytmp into place") || line.contains("Couldn't keep look")
                        || line.contains("index.json was missing") || line.contains("not on the folder's list yet")) bad.append(line).append('\n');
            }
            w.check(guests > 0 && mine == 0, "the export opened the folder as a guest: " + guests + " times, the app " + mine);
            w.check(bad.length() == 0, "no save of the folder's list failed: " + bad);
        });

        try {   // this test's own files go to the folder's Trash
            JoyFolder jf = JoyFolderHome.open(w.app);
            for (FolderIndex.Item it : new java.util.ArrayList<>(jf.index.items())) {
                if (Placement.nameOf(it.path).equals(LOOK + ".vis.json") || Placement.nameOf(it.path).equals(film[0])) jf.trashMany(Collections.singletonList(it.path), System.currentTimeMillis());
            }
            jf.saveIndex();
        } catch (Exception e) {
            w.say("INFO  not cleared away: " + e);
        }
        w.end();
    }

    /**
     * The export by its button, as {@link SoundWalkRig#export} does it, staying on "Export complete": what the person can do with
     * the film shows there once the app has heard of it from the export's process, while the look is still being saved.
     */
    private static void export(SoundWalkRig w, String name) throws Exception {
        w.tap(R.id.btn_export);
        w.see("=Export now", 20_000);
        Emu.sleep(1000);
        View field = w.see("the file's name", v -> v instanceof EditText, 5000);
        SoundWalkRig.ui(() -> { ((EditText) field).setText(name); return null; });
        Emu.sleep(700);
        w.shot("sheet");
        w.tap("=Export now");
        View end = w.look(v -> v.getId() == R.id.export_btn_done, 300_000);
        long from = SystemClock.uptimeMillis();
        if (end == null) { w.words(); throw new AssertionError("no \"Export complete\""); }
        StringBuilder seen = new StringBuilder(), missing = new StringBuilder();
        String[] words = {"Watch", "Share", "Show in Library"};
        int[] ids = {R.id.export_btn_watch, R.id.export_btn_share, R.id.export_btn_library};
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            String word = words[i];
            View b = w.look(v -> v.getId() == id && SoundWalkRig.says(v, "=" + word), Math.max(1, from + BUTTONS_MS - SystemClock.uptimeMillis()));
            if (b == null) missing.append('[').append(word).append("] ");
            else seen.append(word).append(" after ").append(SystemClock.uptimeMillis() - from).append(" ms, ");
        }
        w.shot("complete");
        w.say("INFO  the buttons: " + seen);
        w.check(missing.length() == 0, "Watch, Share and Show in Library are there within 10 s of \"Export complete\"; not there: " + missing);
    }

    /**
     * Watch, touched: the app's player comes up with this very film, reads it whole, and its picture is on the screen: grey with
     * stripes from the start, a red picture on an eighth of it from 2 to 6 s (the project of {@link SoundWalkRig}). "Ready" alone would pass on a black player.
     */
    private static void watch(SoundWalkRig w, String film) throws Exception {
        try {
            w.tap(R.id.export_btn_watch);
            PlayerActivity[] up = {null};
            SoundWalkRig.until(30_000, () -> {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) if (a instanceof PlayerActivity) up[0] = (PlayerActivity) a;
                return up[0] != null;
            });
            w.check(up[0] != null, "a touch on Watch brings the player");
            if (up[0] == null) { w.shot("no-player"); w.words(); return; }
            Uri link = up[0].getIntent().getData();
            w.check(link != null && Placement.nameOf(String.valueOf(link.getLastPathSegment())).equals(film), "with this film: " + link);
            ExoPlayer p = (ExoPlayer) SoundWalkRig.get(up[0], "player");
            boolean ready = SoundWalkRig.until(30_000, () -> (p.getPlaybackState() == Player.STATE_READY || p.getPlaybackState() == Player.STATE_ENDED) && p.getVideoSize().width > 0);
            String now = SoundWalkRig.ui(() -> "state " + p.getPlaybackState() + ", " + p.getVideoSize().width + " x " + p.getVideoSize().height + ", "
                    + p.getDuration() + " ms long, at " + p.getCurrentPosition() + " ms, trouble " + p.getPlayerError());
            w.check(ready, "it opens there: " + now);
            w.check(Math.abs(SoundWalkRig.ui(p::getDuration) - 8000) < 500, "whole, 8 s of it: " + now);
            long from = SystemClock.uptimeMillis();
            String lit = null, red = null;
            int most = 0;
            while (red == null && SystemClock.uptimeMillis() - from < 30_000) {
                int[] got = SoundWalkRig.ui(() -> onScreen(up[0], p));
                String when = (SystemClock.uptimeMillis() - from) + " ms after it was ready, the film at " + got[2] + " ms";
                if (lit == null && got[0] >= 50) lit = when;
                most = Math.max(most, got[1]);
                if (got[1] >= 8) red = when;   // (the block that wanders through the film has red cells too: 1 or 2)
                else Emu.sleep(100);
            }
            w.shot("watched");
            w.say("INFO  its first picture on the screen: " + lit);
            w.check(lit != null, "its picture is on the screen");
            w.check(red != null, "and it runs on to the red picture (2 to 6 s): " + red + ", red on " + most + " % of it");
        } finally {   // back to "Export complete", and to the editor
            SoundWalkRig.ui(() -> {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) if (a instanceof PlayerActivity) a.finish();
                return null;
            });
            w.backFromExport();
        }
    }

    /** What the player shows now: the share of its picture that is not black and the share that is red, in percent, and the film's time. */
    private static int[] onScreen(PlayerActivity a, ExoPlayer p) {
        Bitmap b = ((TextureView) ((PlayerView) a.findViewById(R.id.player_picture)).getVideoSurfaceView()).getBitmap(64, 36);
        int lit = 0, red = 0;
        if (b != null) {
            for (int y = 0; y < 36; y++) for (int x = 0; x < 64; x++) {
                int c = b.getPixel(x, y);
                if (Color.red(c) + Color.green(c) + Color.blue(c) > 90) lit++;
                if (Color.red(c) > 150 && Color.green(c) < 90 && Color.blue(c) < 90) red++;
            }
            b.recycle();
        }
        return new int[]{lit * 100 / (64 * 36), red * 100 / (64 * 36), (int) p.getCurrentPosition()};
    }
}
