package cc.joycreator.avatar.emu;

import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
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
                File f = w.export("film", null);
                film[0] = "TEST_walk_beside_film.mp4";
                w.check(f.length() > 0, "the film is there: " + f.length() + " bytes");
            } finally {
                on.set(false);
                saver.join(400_000);
            }
            w.check(broke.get() == null, "MusicScape's saves: " + broke.get());
            w.check(saves.get() - before >= 3, "the look was saved while the film was made: " + (saves.get() - before) + " times");
        });

        w.step("the folder's list on the disk", () -> {
            EdgeChecks.folderDone();
            JoyFolder jf = JoyFolderHome.open(w.app);
            byte[] raw = jf.readAll(JoyFolder.HIDDEN + "/index.json");
            w.check(raw != null && raw.length > 0, "index.json is there");
            try (FileOutputStream o = new FileOutputStream(new File(w.out, "index.json"))) { o.write(raw); }
            JsonArray items = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("items");
            w.say("INFO  " + items.size() + " files on the list");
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
}
