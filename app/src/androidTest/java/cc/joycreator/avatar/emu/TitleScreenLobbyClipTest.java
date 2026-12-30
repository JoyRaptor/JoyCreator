package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.textlab.LookExport;
import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TextLookShelf;

/**
 * TitleScreen's lobby clip on a phone that has only a software video encoder. The other rooms make no lobby clip there
 * ("a software one would slow the room": the hero keeps what it had); TitleScreen made its clip all the same on
 * leaving, three seconds of film through the software encoder, and that held a slow phone up. The rule is the other
 * rooms' rule: with no hardware H.264 encoder no clip is made, and the answer comes at once. On a phone that has a
 * hardware encoder the clip is made as before. The test reads which of the two this phone is from Android itself
 * (this emulator has only the software one).
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenLobbyClipTest extends EdgeChecks {

    /** Does Android name a hardware H.264 encoder here? (The app's own rule is the same question.) */
    private static boolean hardware() {
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (!type.equalsIgnoreCase("video/avc")) continue;
                String n = info.getName().toLowerCase(java.util.Locale.ROOT);
                boolean hard = android.os.Build.VERSION.SDK_INT >= 29 ? info.isHardwareAccelerated()
                        : !(n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw."));
                Log.i(Emu.TAG, "lobby clip: this phone's H.264 encoder " + info.getName() + (hard ? " is hardware" : " is software"));
                if (hard) return true;
            }
        }
        return false;
    }

    private static JSONObject shipped(Context c, String id) {
        for (TextLookShelf.Item it : TextLookShelf.builtIn(c)) if (id.equals(it.look.optString("id"))) return it.look;
        throw new AssertionError("no built-in look " + id);
    }

    private static File clipIn(File dir) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (f.getName().contains(".hero.")) return f;
        return null;
    }

    /** The clip's maker asked directly, as TitleScreen asks it on leaving. */
    @Test
    public void withOnlyASoftwareEncoderTheClipIsRefusedAtOnce() throws Exception {
        out = Emu.dir("titlescreen-lobby-clip");
        boolean hard = hardware();
        File dir = new File(app.getCacheDir(), "lobby-clip-test");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
        File still = new File(dir, "hero-1.jpg");
        try (FileOutputStream o = new FileOutputStream(still)) { o.write(new byte[]{1}); }
        String[] made = {null};
        CountDownLatch answered = new CountDownLatch(1);
        long t0 = System.currentTimeMillis();
        LookExport.heroClip(app, shipped(app, "dark-steel"), "HELLO", 640, 360, 3.0, still, m -> {
            made[0] = m;
            answered.countDown();
        });
        boolean came = answered.await(180, TimeUnit.SECONDS);
        long took = System.currentTimeMillis() - t0;
        Log.i(Emu.TAG, "lobby clip: asked directly, answered " + came + " after " + took + " ms with " + made[0]);
        check(came, "the clip's maker answers (" + took + " ms)");
        if (hard) {
            check(made[0] != null && new File(made[0]).length() > 0, "a hardware encoder: the clip is made (" + made[0] + ")");
        } else {
            check(made[0] == null, "only a software encoder: no clip is made (" + made[0] + ", after " + took + " ms)");
            check(clipIn(dir) == null, "...and nothing is left beside the still (" + clipIn(dir) + ")");
            check(took < 2000, "...and the answer comes at once, with no film made first (" + took + " ms)");
        }
        assertEquals(log.toString(), 0, fails);
    }

    /** The whole way: the room opened, its picture kept for the lobby, the room left. */
    @Test
    public void leavingTheRoomWithOnlyASoftwareEncoderMakesNoClip() throws Exception {
        out = Emu.dir("titlescreen-lobby-clip");
        boolean hard = hardware();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        File dir = new File(app.getFilesDir(), "textlab");
        TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra(TextLabActivity.EXTRA_LOOK_ID, "dark-steel"));
        folderDone();
        boolean kept = until(60_000, () -> app.getSharedPreferences("textlab", Context.MODE_PRIVATE).getString("hero_image", null) != null);
        check(kept, "the room keeps its picture for the lobby");
        shot("1-the-room");
        ui(() -> {
            field(a.getClass(), "dirty").set(a, false);
            a.finish();
            return null;
        });
        // a software encoder on this emulator needs well under a minute for the three seconds; watched for all of it
        boolean clip = until(hard ? 120_000 : 60_000, () -> clipIn(dir) != null);
        Log.i(Emu.TAG, "lobby clip: after leaving, beside the still: " + java.util.Arrays.toString(dir.list()));
        if (hard) check(clip, "a hardware encoder: leaving makes the lobby's clip");
        else check(!clip, "only a software encoder: leaving makes no clip (" + clipIn(dir) + ")");
        assertEquals(log.toString(), 0, fails);
    }
}
