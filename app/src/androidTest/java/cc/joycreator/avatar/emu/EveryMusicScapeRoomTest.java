package cc.joycreator.avatar.emu;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Every MusicScape look opened in its room as Studio's button opens it, looked at and left (edge hunt 12-24). */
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

    @Test
    public void musicRooms() throws Exception {
        out = Emu.dir("every-music-room");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        Emu.shell("wm size 270x570");        // (drawn in software: a word look at half size starves the whole emulator)
        Emu.shell("wm density 110");
        Emu.sleep(3000);
        CountDownLatch read = new CountDownLatch(1);
        VisLabSession s = VisLabSession.get(app);
        s.whenLoaded(read::countDown);
        Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
        List<String> ids = s.lookIds();
        for (String id : ids) step(id + " in its room", () -> {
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
