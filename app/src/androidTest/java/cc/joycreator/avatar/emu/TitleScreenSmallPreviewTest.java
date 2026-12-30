package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;

import cc.joycreator.textlab.TextLabActivity;

/**
 * On a phone with only a software video encoder TitleScreen makes no lobby clip, and its lobby card is to move all the
 * same: by the older small preview, the look's own 5 x 4 sheet, copied beside the hero's still once the room is left.
 * In the lobby clip's runs that sheet was not there a minute after leaving: those runs, like every run that opens the
 * room through {@link EdgeChecks#open}, hold the previews' maker still for the whole test ({@link EdgeChecks#restShelf},
 * because the cloud emulator draws each little picture in software). This one lets the maker work, waits for the sheet
 * for as long as a person might stay away, and says how long it took. The emulator's time is its own slowness, so it
 * is written down and not held to a limit.
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenSmallPreviewTest extends EdgeChecks {
    /** Longer than this and the lobby has long been looked at without it. */
    private static final long LONGEST_MS = 4 * 60_000L;

    private static boolean hardware() {
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (type.equalsIgnoreCase("video/avc") && android.os.Build.VERSION.SDK_INT >= 29 && info.isHardwareAccelerated()) return true;
            }
        }
        return false;
    }

    private static File sheetIn(File dir) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) {
            String n = f.getName();
            if (n.startsWith("hero-") && n.contains(".sprite.") && !n.endsWith(".part") && f.length() > 0) return f;
        }
        return null;
    }

    /** The preview beside the still the lobby shows now, or null. */
    private static File besideHero(File dir, android.content.SharedPreferences p) {
        String image = p.getString("hero_image", null);
        if (image == null) return null;
        String base = new File(image).getName().replace(".jpg", "") + ".";
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) {
            String n = f.getName();
            if (n.startsWith(base) && n.contains(".sprite.") && !n.endsWith(".part") && f.length() > 0) return f;
        }
        return null;
    }

    private static String names(File dir) {
        String[] n = dir.list();
        if (n == null) return "(no folder)";
        Arrays.sort(n);
        return Arrays.toString(n);
    }

    /** Where the app's own threads that draw or keep previews stand now: tells slow from stuck. */
    private static void threads(String when) {
        for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            StringBuilder b = new StringBuilder();
            boolean ours = false;
            int n = 0;
            for (StackTraceElement el : e.getValue()) {
                String c = el.getClassName();
                if (c.startsWith("cc.joycreator.textlab") || c.startsWith("com.fadcam.vislab.studio.OffscreenGl")) ours = true;
                if (n++ < 14) b.append(" < ").append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(el.getMethodName()).append(':').append(el.getLineNumber());
            }
            if (ours) Log.i(Emu.TAG, "small preview: " + when + ", thread " + e.getKey().getName() + " " + e.getKey().getState() + b);
        }
    }

    @Test
    public void afterTheRoomIsLeftItsSmallPreviewStandsBesideTheStill() throws Exception {
        Assume.assumeFalse("SKIPPED: this phone has a hardware encoder, its lobby card plays the clip", hardware());
        rests = false;   // the maker must work here: its picture is what this test waits for
        out = Emu.dir("titlescreen-small-preview");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        File dir = new File(app.getFilesDir(), "textlab"), cache = new File(app.getCacheDir(), "textlab/previews");
        TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra(TextLabActivity.EXTRA_LOOK_ID, "dark-steel"));
        folderDone();
        boolean kept = until(60_000, () -> app.getSharedPreferences("textlab", Context.MODE_PRIVATE).getString("hero_image", null) != null);
        check(kept, "the room keeps its picture for the lobby");
        Log.i(Emu.TAG, "small preview: before leaving, beside the still " + names(dir) + ", previews made " + names(cache));
        ui(() -> {
            field(a.getClass(), "dirty").set(a, false);
            a.finish();
            return null;
        });
        long t0 = System.currentTimeMillis(), said = 0;
        File sheet = null;
        while (sheet == null && System.currentTimeMillis() - t0 < LONGEST_MS) {
            Emu.sleep(2000);
            sheet = sheetIn(dir);
            long now = System.currentTimeMillis() - t0;
            if (sheet == null && now - said >= 30_000) {
                said = now;
                threads(now / 1000 + " s");
                Log.i(Emu.TAG, "small preview: " + now / 1000 + " s after leaving, beside the still " + names(dir) + ", previews made " + names(cache));
            }
        }
        long took = System.currentTimeMillis() - t0;
        Log.i(Emu.TAG, "small preview: " + (sheet == null ? "not there" : sheet.getName() + ", " + sheet.length() + " bytes,") + " " + took / 1000
                + " s after leaving; beside the still " + names(dir) + ", previews made " + names(cache));
        check(sheet != null, "the small preview stands beside the still (" + took / 1000 + " s after leaving; " + names(dir) + ")");
        assertEquals(log.toString(), 0, fails);
    }

    /**
     * The fault the first test met by chance (run 52702291253): the room saved a newer still a moment after it was
     * left, while the first still's moving picture was being asked for. The newer still was turned away, the first
     * one's answer was thrown away, and the lobby's card stood still. Here that order is made on purpose, after the
     * room is gone so that nobody else saves a still: the main thread is held between the leaving and its answer, and
     * the newer still is saved in between.
     */
    @Test
    public void aStillSavedJustAfterLeavingGetsThePreviewToo() throws Exception {
        Assume.assumeFalse("SKIPPED: this phone has a hardware encoder, its lobby card plays the clip", hardware());
        rests = false;
        out = Emu.dir("titlescreen-small-preview");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        File dir = new File(app.getFilesDir(), "textlab");
        android.content.SharedPreferences p = app.getSharedPreferences("textlab", Context.MODE_PRIVATE);
        TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra(TextLabActivity.EXTRA_LOOK_ID, "dark-steel"));
        folderDone();
        check(until(60_000, () -> p.getString("hero_image", null) != null), "the room keeps its picture for the lobby");
        // The room is left first and its still has its preview: from here on nobody but this test saves a still.
        ui(() -> {
            field(a.getClass(), "dirty").set(a, false);
            a.finish();
            return null;
        });
        check(until(LONGEST_MS, () -> besideHero(dir, p) != null), "the room's own still has its small preview first (" + names(dir) + ")");
        String first = p.getString("hero_image", "");
        Class<?> hero = Class.forName("cc.joycreator.textlab.TlLobbyHero");
        java.lang.reflect.Method leaving = hero.getDeclaredMethod("leaving", Context.class);
        java.lang.reflect.Method save = hero.getDeclaredMethod("save", Context.class, android.graphics.Bitmap.class, String.class, String.class, String.class, String.class);
        leaving.setAccessible(true);
        save.setAccessible(true);
        boolean[] changed = {false};
        ui(() -> {
            leaving.invoke(null, app);   // asks for the first still's moving picture; its answer waits behind this block
            Emu.sleep(5);                // the newer still's name is its time: never the same as the first one's
            save.invoke(null, app, android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888),
                    p.getString("hero_name", ""), p.getString("hero_key", ""), p.getString("hero_look", ""), p.getString("hero_words", ""));
            long t = System.currentTimeMillis();
            while (first.equals(p.getString("hero_image", "")) && System.currentTimeMillis() - t < 5000) Emu.sleep(50);
            changed[0] = !first.equals(p.getString("hero_image", ""));
            Emu.sleep(500);              // the saving thread has asked for its moving picture by now, and been turned away
            return null;
        });
        check(changed[0], "a newer still was saved while the first one's answer was on its way");
        String newer = p.getString("hero_image", "");
        String base = new File(newer).getName().replace(".jpg", "");
        Log.i(Emu.TAG, "small preview: first still " + new File(first).getName() + ", newer still " + new File(newer).getName());
        long t0 = System.currentTimeMillis();
        File sheet = null;
        while (sheet == null && System.currentTimeMillis() - t0 < 90_000) {
            Emu.sleep(1000);
            File s = besideHero(dir, p);
            if (s != null && s.getName().startsWith(base + ".")) sheet = s;
        }
        long took = System.currentTimeMillis() - t0;
        Log.i(Emu.TAG, "small preview: newer still: " + (sheet == null ? "no preview" : sheet.getName() + ", " + sheet.length() + " bytes,") + " "
                + took / 1000 + " s after; beside the still " + names(dir));
        check(sheet != null, "the newer still has its small preview (" + took / 1000 + " s after; " + names(dir) + ")");
        assertEquals(log.toString(), 0, fails);
    }
}
