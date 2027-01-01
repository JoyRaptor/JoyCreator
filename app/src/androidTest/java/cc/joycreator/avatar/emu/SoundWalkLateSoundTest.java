package cc.joycreator.avatar.emu;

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
import java.util.TreeMap;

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

    static TreeMap<Integer, Double> exported(SoundWalkRig w, FaditorProject p) throws Exception {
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
            for (int late : new int[]{170, 340}) {
                // At a film's very start the silence before the sound is made afterwards and plays no faster: the sound is that much late,
                // as it was before (row STU-fastfirst). More than that is this row's.
                double known = speed > 1 ? late * (1 - 1 / speed) : 0;
                TreeMap<Integer, Double> came = exported(w, project(w, speed, way(0, address(w, film(w, "late-" + late), false), hum)));
                came.replaceAll((second, at) -> at - known);
                held(w, late + " ms late, a file, one clip, speed " + speed + (known > 0 ? ", but for the " + Math.round(known) + " ms of STU-fastfirst" : ""), late, right, came);
            }
        });
        w.end();
    }
}
