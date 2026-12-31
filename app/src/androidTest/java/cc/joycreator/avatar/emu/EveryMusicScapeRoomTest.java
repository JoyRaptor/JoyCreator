package cc.joycreator.avatar.emu;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Every MusicScape look opened in its room as Studio's button opens it, looked at and left (edge hunt 12-24). Here every second one,
 * from the first; the others are {@link EveryMusicScapeRoomOthersTest}'s: all 43 take the emulator about as long as a class may last there.
 */
// ("MusicScape" in this class's name is what has the cloud run wait for a slow picture: avatar-emulator.yml marks such a class as being debugged.)
@RunWith(AndroidJUnit4.class)
public class EveryMusicScapeRoomTest extends ImpatientChecks {
    /** What the room answers, however busy the emulator is drawing (its answer is given up after two seconds). */
    private static String patient(java.util.concurrent.Callable<String> c) throws Exception {
        for (int i = 0; ; i++) try {
            return c.call();
        } catch (IllegalStateException e) {
            if (i == 20) throw e;
            Emu.sleep(1000);
        }
    }

    /** Every second look, from the first (0) or the second (1). */
    static List<String> half(List<String> ids, int which) {
        List<String> l = new ArrayList<>();
        for (int i = which; i < ids.size(); i += 2) l.add(ids.get(i));
        return l;
    }

    @Test
    public void musicRooms() throws Exception { rooms(0, "every-music-room"); }

    void rooms(int which, String dir) throws Exception {
        out = Emu.dir(dir);
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        Emu.shell("wm size 270x570");        // (drawn in software: a word look at half size starves the whole emulator)
        Emu.shell("wm density 110");
        Emu.sleep(3000);
        CountDownLatch read = new CountDownLatch(1);
        VisLabSession s = VisLabSession.get(app);
        s.whenLoaded(read::countDown);
        Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
        List<String> ids = s.lookIds(), both = new ArrayList<>(half(ids, 0)), shipped = new ArrayList<>();
        both.addAll(half(ids, 1));
        check(both.size() == ids.size() && new HashSet<>(both).equals(new HashSet<>(ids)), "the two classes have every look between them, none twice (" + ids.size() + ")");
        for (String f : app.getAssets().list("vislab/scenes")) if (f.endsWith(".vis.json")) shipped.add(f.substring(0, f.length() - ".vis.json".length()));
        shipped.removeAll(ids);
        check(shipped.isEmpty(), "every look that comes with the app is in the room's list (not there: " + shipped + ")");
        for (String id : half(ids, which)) step(id + " in its room", () -> {
            String was = patient(() -> s.lookJson(id));
            VisLabActivity a = open(VisLabActivity.class, new Intent().putExtra(VisLabActivity.EXTRA_LOOK, id).putExtra("vislab_still", true));
            Emu.sleep(9000);                      // (the first picture of a heavy look takes a slow machine this long)
            check(id.equals(new JSONObject(patient(s::currentLookJson)).getString("id")), id + ": Studio's way in opens the look asked for");
            shot(id + "-room");
            ui(() -> { a.finish(); return null; });
            until(60_000, a::isDestroyed);
            check(was.equals(patient(() -> s.lookJson(id))), id + ": looked at and left, it is as it was");
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
