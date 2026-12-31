package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/**
 * STATE: getting the sound out. A project with one sound at half and cut at 5 s, left and opened again, exported by the Export
 * button as sound only and as one file a lane: the same sounds, at the same levels and moments. From the playhead to the end is
 * joined by our FFmpeg, an ARM library that does not run on an Intel emulator, so that one is a test of its own.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkExportTest {
    @Test public void export() throws Exception {
        SoundWalkRig w = new SoundWalkRig("export");
        w.open(w.project());
        double[] set = {0.5};
        w.step("song at half, cut at 5 s; left and opened again", () -> set[0] = halfAndCut(w));
        w.step("sound only", () -> {
            SoundWalkRig.Film f = new SoundWalkRig.Film(w.export("sound", () -> w.tick("Export audio only")), false);
            w.say("INFO  sound only is " + f);
            w.check(f.pictures == 0, "no picture in it");
            w.check(Math.abs(f.lengthMs - 8000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, "as long as the film: " + f.lengthMs + " ms");
            song(w, f, set[0], 0);
            w.level(f, "hum", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 4.8, 5.2, 7);
        });
        w.step("a file for each lane", () -> {
            int from = w.filesTold();
            w.export("stems", () -> w.tick("Stems"));
            List<File> all = w.filesSince(from, 2);
            int song = 0, hum = 0;
            double both = 0;
            SoundWalkRig.Film[] sum = new SoundWalkRig.Film[2];
            for (File one : all) {
                SoundWalkRig.Film f = new SoundWalkRig.Film(one, false);
                double s = f.at(2, SoundWalkRig.SONG) / SoundWalkRig.SONG_AT, h = f.at(2, SoundWalkRig.HUM) / SoundWalkRig.HUM_AT;
                w.say("INFO  a stem: " + f + String.format(java.util.Locale.US, ", song %.2f, hum %.2f", s, h));
                if (s > 0.1) { song++; sum[0] = f; }
                if (h > 0.1) { hum++; sum[1] = f; }
                if (s > 0.1 && h > 0.1) both++;
                w.check(Math.abs(f.lengthMs - 8000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, "each stem is as long as the film: " + f.lengthMs + " ms");
            }
            w.check(song == 1 && hum == 1 && both == 0, "song in one file, hum in another: " + all.size() + " files");
            if (sum[0] != null) song(w, sum[0], set[0], 0);
            if (sum[1] != null) w.level(sum[1], "hum", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 4.8, 5.2, 7);
        });
        w.end();
    }

    @Test public void playheadToEnd() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: our FFmpeg is an ARM library and does not run translated",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        SoundWalkRig w = new SoundWalkRig("export-range");
        w.open(w.project());
        double[] set = {0.5};
        w.step("song at half, cut at 5 s; left and opened again", () -> set[0] = halfAndCut(w));
        w.step("from the playhead at 3 s to the end", () -> {
            w.goTo(3);
            SoundWalkRig.Film f = new SoundWalkRig.Film(w.export("range", () -> w.tap("Playhead to end")), false);
            w.say("INFO  the range is " + f);
            w.check(Math.abs(f.lengthMs - 5000) <= SoundWalkRig.LENGTH_TOLERANCE_MS && Math.abs(f.pictures - 5 * SoundWalkRig.FPS) <= 1, "5 s of film: " + f);
            song(w, f, set[0], 3);
            w.level(f, "hum", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 1.8, 2.2, 4.5);
        });
        w.end();
    }

    private static double halfAndCut(SoundWalkRig w) throws Exception {
        w.pick(w.sound("song"));
        w.volumeBar(0.5);
        w.tap(R.id.volume_drawer_close);
        double set = w.sound("song").getVolumeLevel();
        w.cutOff("song", 5);
        w.leaveAndReopen();
        w.say("INFO  " + w.told());
        return set;
    }

    /** Song at the level set until 5 s of the project, in a file that begins {@code late} seconds in. */
    private static void song(SoundWalkRig w, SoundWalkRig.Film f, double set, double late) {
        w.level(f, "song to its cut at 5 s", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                new double[]{3.5 - late, 4.8 - late, 5.2 - late, 7 - late}, new double[]{set, set, 0, 0});
    }
}
