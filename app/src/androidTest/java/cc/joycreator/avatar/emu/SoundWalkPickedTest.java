package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.WAYS;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.address;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.film;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.held;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.project;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.way;

import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;

/**
 * STATE, STU-aacindex: picked films (content://) whose first piece of sound plays 21 ms before 0: one that is whole, one whose sound has
 * holes, one whose clock is 1 % off (tools/picked-films.py). Each click against the whole film's, whose sound's sum is said too: with and
 * without the mend it has to be the same.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkPickedTest {
    /** The first piece of sound, ms, by Android's reader. */
    private static double first(SoundWalkRig w, Uri u) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(w.app, u, null);
            for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) x.selectTrack(i);
            return x.getSampleTime() / 1000.0;
        } finally {
            x.release();
        }
    }

    private static TreeMap<Integer, Double> exported(SoundWalkRig w, String who, FaditorProject p) throws Exception {
        File to = new File(w.app.getCacheDir(), "TEST_picked.m4a");
        SoundWalkRig.Film f = new SoundWalkRig.Film(SoundWalkHolesTest.made(w, "sound.m4a", (x, l) -> x.exportAudioOnly(p, to.getPath(), l)), false);
        CRC32 sum = new CRC32();
        for (double v : f.left) { int q = (int) Math.round(v * 32768); sum.update(q); sum.update(q >> 8); }
        w.say(String.format(Locale.US, "INFO  %s: %d ms, its sound's sum %08x", who, f.lengthMs, sum.getValue()));
        TreeMap<Integer, Double> at = new TreeMap<>();
        for (Map.Entry<Integer, Integer> c : SoundWalkHolesTest.clicks(f.left, f.rate).entrySet()) at.put(c.getKey(), c.getValue() * 1000.0 / f.rate);
        return at;
    }

    @Test public void films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("picked-films");
        Uri hum = address(w, film(w, "hum"), false), whole = address(w, film(w, "late-0"), true);
        w.step("the export's sound", () -> {
            for (int way : new int[]{0, 1}) {
                TreeMap<Integer, Double> right = exported(w, "whole, " + WAYS[way], project(w, 1, way(way, whole, hum)));
                w.check(right.size() == (way == 0 ? 19 : 16), "whole, " + WAYS[way] + ": " + right.size() + " clicks");
                for (String name : new String[]{"picked-hole", "picked-clock"}) {
                    Uri film = address(w, film(w, name), true);
                    double first = first(w, film);
                    w.check("content".equals(film.getScheme()) && first < 0, name + ": its sound begins at " + first + " ms");
                    held(w, name + ", " + WAYS[way], 0, right, exported(w, name + ", " + WAYS[way], project(w, 1, way(way, film, hum))));
                }
            }
        });
        w.step("the whole film, its picture too", () -> {
            for (String name : new String[]{"late-0", "picked-hole"}) {
                FaditorProject p = project(w, 1, way(1, address(w, film(w, name), true), hum));
                File f = SoundWalkHolesTest.made(w, "film.mp4", (x, l) -> x.export(p));
                SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
                TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(heard.left, heard.rate);
                TreeMap<Integer, Double> off = new TreeMap<>();
                for (int s : new int[]{1, 9, 19}) {
                    double seen = SoundWalkHolesTest.jumps(f, s > 9 ? s - 3 : s);
                    if (at.containsKey(s) && !Double.isNaN(seen)) off.put(s, at.get(s) * 1000.0 / heard.rate - seen);
                }
                SoundWalkHolesTest.told(w, "film, " + name + ", cut in two: the click against its picture", off, 3, SoundWalkHolesTest.MAY + 1000.0 / SoundWalkHolesTest.FPS);
            }
        });
        w.end();
    }
}