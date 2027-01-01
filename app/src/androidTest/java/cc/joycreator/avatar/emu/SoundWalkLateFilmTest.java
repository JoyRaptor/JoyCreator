package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.WAYS;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.address;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.exported;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.film;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.held;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.project;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.way;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Consumer;

/** STATE, STU-latesound: what Android's reader says of such a film, a late sound written by Android itself, and a whole film with its picture. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkLateFilmTest {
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
                    if (late == 0 && u == picked && b.equals("nothing")) {
                        // its first piece plays 21 ms before 0, where AacIndex stops reading a picked film: no late sound here, a row of its own
                        w.say("MEASURED  " + late + " ms late, content://: the export knows no times");
                        continue;
                    }
                    double at = b.equals("nothing") ? Double.NaN : Double.parseDouble(b.split(",")[0]);
                    w.check(Math.abs(at - late) < 30, late + " ms late, " + u.getScheme() + "://: the export believes " + b);
                }
            }
        });
        w.end();
    }

    @Test public void films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("latesound-whole");
        Uri hum = address(w, film(w, "hum"), false);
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
