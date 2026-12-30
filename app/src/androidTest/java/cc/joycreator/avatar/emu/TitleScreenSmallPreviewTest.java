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
 * In the lobby clip's runs that sheet was not there a minute after leaving. This waits for it for as long as a person
 * might stay away, and says how long it took and what the folder and the previews' cache held meanwhile.
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenSmallPreviewTest extends EdgeChecks {
    /** Longer than this and the lobby has long been looked at without it. */
    private static final long LONGEST_MS = 8 * 60_000L;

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

    /** What the room's hero keeper and the previews' maker hold now (read from outside, nothing changed). */
    private void state() {
        try {
            Class<?> hero = Class.forName("cc.joycreator.textlab.TlLobbyHero");
            android.content.SharedPreferences p = app.getSharedPreferences("textlab", Context.MODE_PRIVATE);
            String look = p.getString("hero_look", null), words = p.getString("hero_words", null);
            Log.i(Emu.TAG, "small preview: state: clipping " + field(hero, "clipping").get(null) + ", left " + field(hero, "left").get(null)
                    + ", look " + (look == null ? "none" : look.length() + " letters, id " + new org.json.JSONObject(look).optString("id"))
                    + ", words " + (words == null ? "none" : "\"" + words + "\"") + ", lobby pictures "
                    + com.fadcam.ui.lobby.hero.HeroPrefs.mode(app));
            Class<?> pc = Class.forName("cc.joycreator.textlab.TextLabPreviews");
            Object pv = field(pc, "instance").get(null);
            if (pv == null) {
                Log.i(Emu.TAG, "small preview: state: the previews' maker was never asked for");
                return;
            }
            Object gl = field(pc, "gl").get(pv);
            java.util.Map<?, ?> waiting = (java.util.Map<?, ?>) field(pc, "chipWaiting").get(pv);
            StringBuilder b = new StringBuilder("small preview: state: waiting for " + waiting.keySet() + ", GL ");
            if (gl == null) b.append("never started");
            else {
                Thread t = (Thread) field(gl.getClass(), "thread").get(gl);
                b.append("ready ").append(field(gl.getClass(), "ready").get(gl)).append(", thread alive ").append(t.isAlive()).append(' ').append(t.getState());
                int n = 0;
                for (StackTraceElement el : t.getStackTrace()) if (n++ < 10) b.append(" < ").append(el.getClassName()).append('.').append(el.getMethodName()).append(':').append(el.getLineNumber());
            }
            Log.i(Emu.TAG, b.toString());
        } catch (Throwable e) {
            Log.w(Emu.TAG, "small preview: state not read", e);
        }
    }

    /** The same ask the room makes after a refusal, made here: does the maker answer at all, and with what? */
    private void askMyself() {
        try {
            android.content.SharedPreferences p = app.getSharedPreferences("textlab", Context.MODE_PRIVATE);
            org.json.JSONObject look = new org.json.JSONObject(p.getString("hero_look", "{}"));
            String words = p.getString("hero_words", "");
            long t0 = System.currentTimeMillis();
            Log.i(Emu.TAG, "small preview: asking the maker myself");
            ui(() -> {
                cc.joycreator.textlab.TextLabPreviews.get(app).chip(look, words, f -> Log.i(Emu.TAG, "small preview: the maker answered me after "
                        + (System.currentTimeMillis() - t0) + " ms with " + (f == null ? "nothing" : f.getName() + ", " + f.length() + " bytes")));
                return null;
            });
        } catch (Throwable e) {
            Log.w(Emu.TAG, "small preview: my own ask failed", e);
        }
    }

    @Test
    public void afterTheRoomIsLeftItsSmallPreviewStandsBesideTheStill() throws Exception {
        Assume.assumeFalse("SKIPPED: this phone has a hardware encoder, its lobby card plays the clip", hardware());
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
                if (now < 60_000) state();
                if (now >= 60_000 && now < 90_000) askMyself();
                Log.i(Emu.TAG, "small preview: " + now / 1000 + " s after leaving, beside the still " + names(dir) + ", previews made " + names(cache));
            }
        }
        long took = System.currentTimeMillis() - t0;
        Log.i(Emu.TAG, "small preview: " + (sheet == null ? "not there" : sheet.getName() + ", " + sheet.length() + " bytes,") + " " + took / 1000
                + " s after leaving; beside the still " + names(dir) + ", previews made " + names(cache));
        check(sheet != null, "the small preview stands beside the still (" + took / 1000 + " s after leaving; " + names(dir) + ")");
        check(sheet == null || took <= 60_000, "...within a minute of leaving (" + took / 1000 + " s)");
        assertEquals(log.toString(), 0, fails);
    }
}
