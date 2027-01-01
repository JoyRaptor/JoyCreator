package cc.joycreator.avatar.emu;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * STATE, STU-latesound: films whose sound begins later than their picture, as edited films from elsewhere often do, put in Studio as they
 * are. Every click is held against the same film whose sound is there from the beginning. The films are FFmpeg's (tools/late-films.py):
 * the emulator cannot run the app's own. "picked" is a content:// address, as a film of over 25 MB keeps it when it is picked; the
 * system's picker itself is not walked.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkLateSoundTest {
    static final long END = 20_000;
    static final int[] LATE = {170, 340, 2500};

    static final class Part {
        final Uri film;
        final long in, out;
        Part(Uri film, long in, long out) { this.film = film; this.in = in; this.out = out; }
    }

    static File film(SoundWalkRig w, String name) throws Exception {
        File to = new File(w.app.getFilesDir(), "TEST_latesound_" + name + ".mp4");
        try (InputStream in = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("latesound/" + name + ".mp4");
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return to;
    }

    static Uri address(SoundWalkRig w, File f, boolean picked) {
        return picked ? FileProvider.getUriForFile(w.app, w.app.getPackageName() + ".provider", f) : Uri.fromFile(f);
    }

    static FaditorProject project(SoundWalkRig w, float speed, Part... parts) {
        FaditorProject p = new FaditorProject("TEST sound walk " + w.walk);
        for (Part q : parts) {
            Clip c = new Clip(q.film, END);
            c.setOutPointMs(q.out);
            c.setInPointMs(q.in);
            c.setSpeedMultiplier(speed);
            p.getTimeline().addClip(c);
        }
        return p;
    }

    static final String[] WAYS = {"one clip", "cut in two", "its start, then another clip", "after another clip"};

    static Part[] way(int i, Uri film, Uri other) {
        switch (i) {
            case 0: return new Part[]{new Part(film, 0, END)};
            case 1: return new Part[]{new Part(film, 0, 9500), new Part(film, 12_500, END)};
            case 2: return new Part[]{new Part(film, 0, 9500), new Part(other, 0, 3000), new Part(film, 12_500, END)};
            default: return new Part[]{new Part(other, 0, 3000), new Part(film, 0, END)};
        }
    }

    private static TreeMap<Integer, Double> exported(SoundWalkRig w, FaditorProject p) throws Exception {
        File to = new File(w.app.getCacheDir(), "TEST_latesound.m4a");
        SoundWalkRig.Film f = new SoundWalkRig.Film(SoundWalkHolesTest.made(w, "sound.m4a", (x, l) -> x.exportAudioOnly(p, to.getPath(), l)), false);
        TreeMap<Integer, Double> at = new TreeMap<>();
        for (java.util.Map.Entry<Integer, Integer> c : SoundWalkHolesTest.clicks(f.left, f.rate).entrySet()) at.put(c.getKey(), c.getValue() * 1000.0 / f.rate);
        return at;
    }

    /** Each click of the late film against the same click of the one in time. */
    static void held(SoundWalkRig w, String who, int late, TreeMap<Integer, Double> right, TreeMap<Integer, Double> came) {
        TreeMap<Integer, Double> off = new TreeMap<>();
        int want = 0;
        for (int s : right.keySet()) {
            if (s * 1000 < late) continue;
            want++;
            if (came.containsKey(s)) off.put(s, came.get(s) - right.get(s));
        }
        SoundWalkHolesTest.told(w, who, off, want, SoundWalkHolesTest.MAY);
    }

    // ── what the readers say ────────────────────────────────────────────────────────────────────────────────────

    private interface Source { void in(MediaExtractor x) throws Exception; }

    private static String first(Source s) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            s.in(x);
            for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) x.selectTrack(i);
            long a = x.getSampleTime();
            x.advance();
            return String.format(Locale.US, "%.1f, %.1f", a / 1000.0, x.getSampleTime() / 1000.0);
        } finally {
            x.release();
        }
    }

    /** When the export believes the first two pieces play. */
    private static String believed(SoundWalkRig w, Uri u) throws Exception {
        Class<?> c = Class.forName("com.fadcam.ui.faditor.export.AacIndex");
        Method of = c.getDeclaredMethod("of", Context.class, Uri.class, Consumer.class);
        of.setAccessible(true);
        Object ix = of.invoke(null, w.app, u, (Consumer<String>) s -> { });
        if (ix == null) return "nothing";
        Field f = c.getDeclaredField("pts");
        f.setAccessible(true);
        long[] t = (long[]) f.get(ix);
        return String.format(Locale.US, "%.1f, %.1f", t[0] / 1000.0, t[1] / 1000.0);
    }

    @Test public void readers() throws Exception {
        SoundWalkRig w = new SoundWalkRig("latesound-readers");
        w.step("when the first two pieces of sound play, ms", () -> {
            w.say("INFO  Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
            for (int late : new int[]{0, 170, 340, 500, 2500}) {
                File f = film(w, "late-" + late);
                Uri picked = address(w, f, true), own = address(w, f, false);
                w.say("MEASURED  " + late + " ms late: Android's reader by path " + first(x -> x.setDataSource(f.getPath())) + "; by file:// " + first(x -> x.setDataSource(w.app, own, null))
                        + "; by content:// " + first(x -> x.setDataSource(w.app, picked, null)));
                for (Uri u : new Uri[]{own, picked}) {
                    String b = believed(w, u);
                    double at = Double.parseDouble(b.split(",")[0]);
                    w.check(Math.abs(at - late) < 30, late + " ms late, " + u.getScheme() + "://: the export believes " + b);
                }
            }
        });
        w.end();
    }

    // ── the film and the preview ────────────────────────────────────────────────────────────────────────────────

    @Test public void films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("latesound-films");
        Uri hum = address(w, film(w, "hum"), false), whole = address(w, film(w, "late-0"), false);
        for (int i = 0; i < WAYS.length; i++) {
            int way = i;
            w.step("the export's sound, " + WAYS[i], () -> {
                TreeMap<Integer, Double> right = exported(w, project(w, 1, way(way, whole, hum)));
                w.check(right.size() == (way == 0 || way == 3 ? 19 : 16), "in time, " + WAYS[way] + ": " + right.size() + " clicks");
                for (int late : LATE) for (boolean picked : new boolean[]{false, true}) {
                    Uri film = address(w, film(w, "late-" + late), picked);
                    held(w, late + " ms late, " + (picked ? "picked" : "a file") + ", " + WAYS[way], late, right, exported(w, project(w, 1, way(way, film, hum))));
                }
            });
        }
        for (float speed : new float[]{0.5f, 1.5f}) w.step("the export's sound, speed " + speed, () -> {
            TreeMap<Integer, Double> right = exported(w, project(w, speed, way(0, whole, hum)));
            for (int late : new int[]{170, 340})
                held(w, late + " ms late, a file, one clip, speed " + speed, late, right, exported(w, project(w, speed, way(0, address(w, film(w, "late-" + late), false), hum))));
        });
        w.step("written by Android's own muxer", () -> {
            List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.late(w);
            for (int way : new int[]{0, 1, 3}) {
                TreeMap<Integer, Double> right = null;
                for (SoundWalkHolesTest.Made m : all) {
                    TreeMap<Integer, Double> at = exported(w, project(w, 1, way(way, Uri.fromFile(m.file), hum)));
                    if (right == null) right = at;
                    else held(w, m.name + ", " + WAYS[way], 340, right, at);
                }
            }
        });
        w.step("the whole film, its picture too", () -> {
            for (boolean picked : new boolean[]{false, true}) {
                int way = picked ? 0 : 1;
                FaditorProject p = project(w, 1, way(way, address(w, film(w, "late-340"), picked), hum));
                File f = SoundWalkHolesTest.made(w, "film.mp4", (x, l) -> x.export(p));
                SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
                TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(heard.left, heard.rate);
                TreeMap<Integer, Double> off = new TreeMap<>();
                for (int s : new int[]{1, 9, 19}) {
                    double seen = SoundWalkHolesTest.jumps(f, way == 1 && s > 9 ? s - 3 : s);
                    if (at.containsKey(s) && !Double.isNaN(seen)) off.put(s, at.get(s) * 1000.0 / heard.rate - seen);
                }
                SoundWalkHolesTest.told(w, "film, 340 ms late, " + (picked ? "picked" : "a file") + ", " + WAYS[way] + ": the click against its picture", off, 3, SoundWalkHolesTest.MAY + 1000.0 / SoundWalkHolesTest.FPS);
            }
        });
        w.end();
    }
}
