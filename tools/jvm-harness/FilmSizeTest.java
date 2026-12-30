import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FilmSize;

import java.util.Arrays;

/** STU-g1 (12-29): the film's size in pixels for every shape, and what an export size makes of it. Pure Java. */
public class FilmSizeTest {
    static int bad = 0, n = 0;
    static void check(String name, boolean ok) { n++; System.out.println((ok ? "PASS  " : "FAIL  ") + name); if (!ok) bad++; }
    static void is(String name, int[] got, int w, int h) {
        check(name + " = " + w + " x " + h + " (got " + (got == null ? "null" : got[0] + " x " + got[1]) + ")",
                got != null && got[0] == w && got[1] == h);
    }

    public static void main(String[] a) {
        // The owner's case: a 4:3 clip in a 16:9 film. It was 1440 x 810.
        is("a 1440 x 1080 clip, film 16:9", FilmSize.of("16_9", 1440, 1080), 1920, 1080);
        is("a 1920 x 1080 clip, film 16:9", FilmSize.of("16_9", 1920, 1080), 1920, 1080);
        is("a 1920 x 1080 clip, film 9:16", FilmSize.of("9_16", 1920, 1080), 1080, 1920);
        is("an upright 1080 x 1920 clip, film 16:9", FilmSize.of("16_9", 1080, 1920), 1920, 1080);
        is("a 1920 x 1080 clip, film 1:1", FilmSize.of("1_1", 1920, 1080), 1080, 1080);
        is("a 1920 x 1080 clip, film 4:3", FilmSize.of("4_3", 1920, 1080), 1440, 1080);
        is("a 1920 x 1080 clip, film 3:4", FilmSize.of("3_4", 1920, 1080), 1080, 1440);
        is("a 1920 x 1080 clip, film 4:5", FilmSize.of("4_5", 1920, 1080), 1080, 1350);
        is("a 1920 x 1080 clip, film 21:9", FilmSize.of("21_9", 1920, 1080), 2520, 1080);
        is("Joybot's old spelling 9:16", FilmSize.of("9:16", 1920, 1080), 1080, 1920);
        // Nothing of a big clip is thrown away, and a small clip is not blown up past the next step.
        is("a 4K clip, film 16:9", FilmSize.of("16_9", 3840, 2160), 3840, 2160);
        is("a 4K clip, film 9:16", FilmSize.of("9_16", 3840, 2160), 2160, 3840);
        is("a 1280 x 720 clip, film 16:9", FilmSize.of("16_9", 1280, 720), 1280, 720);
        is("a 640 x 360 clip, film 16:9", FilmSize.of("16_9", 640, 360), 640, 360);
        is("a 640 x 360 clip, film 1:1", FilmSize.of("1_1", 640, 360), 360, 360);
        // An odd phone recording lands on a size with a name.
        is("an 886 x 1920 screen recording, film 9:16", FilmSize.of("9_16", 886, 1920), 1080, 1920);
        is("an 886 x 1920 screen recording, film 16:9", FilmSize.of("16_9", 886, 1920), 1920, 1080);
        // Outside the steps a clip keeps its own short side.
        is("a 64 x 48 clip, film 16:9", FilmSize.of("16_9", 64, 48), 84, 48);
        is("an 8K clip, film 16:9", FilmSize.of("16_9", 7680, 4320), 7680, 4320);
        is("no clip yet", FilmSize.of("16_9", 0, 0), 0, 0);
        // The clip's own size, and a typed size.
        is("as the first clip", FilmSize.of("original", 1440, 1080), 1440, 1080);
        is("an unknown key is the clip's own", FilmSize.of("nonsense", 1440, 1080), 1440, 1080);
        is("a typed size", FilmSize.of("custom_1001_777", 1920, 1080), 1000, 776);
        check("a typed key reads back", Arrays.equals(FilmSize.custom("custom_1080_1920"), new int[]{1080, 1920}));
        check("a ratio key is not a typed size", FilmSize.custom("16_9") == null);
        check("a broken typed key is none", FilmSize.custom("custom_x_9") == null && FilmSize.custom("custom_0_9") == null);
        for (String k : new String[]{"16_9", "9_16", "1_1", "4_3", "3_4", "4_5", "21_9"}) {
            for (int[] s : new int[][]{{1920, 1080}, {1080, 1920}, {1440, 1080}, {886, 1920}, {641, 479}, {3840, 2160}}) {
                int[] d = FilmSize.of(k, s[0], s[1]);
                int[] r = FilmSize.ratio(k);
                check(k + " from " + s[0] + " x " + s[1] + ": even sides, the shape asked for, the clip's short side kept",
                        d[0] % 2 == 0 && d[1] % 2 == 0
                                && Math.abs((double) d[0] / d[1] - (double) r[0] / r[1]) < 0.01
                                && Math.min(d[0], d[1]) >= Math.min(s[0], s[1]) - 1);
            }
        }
        // Export sizes: smaller only.
        is("1080p of a 4K film", FilmSize.capped(new int[]{3840, 2160}, ExportSettings.Resolution.FHD_1080P), 1920, 1080);
        is("720p of a Full HD film", FilmSize.capped(new int[]{1920, 1080}, ExportSettings.Resolution.HD_720P), 1280, 720);
        is("720p of an upright Full HD film", FilmSize.capped(new int[]{1080, 1920}, ExportSettings.Resolution.HD_720P), 720, 1280);
        is("480p of a Full HD film", FilmSize.capped(new int[]{1920, 1080}, ExportSettings.Resolution.SD_480P), 854, 480);
        is("1080p of a 720p film is not made bigger", FilmSize.capped(new int[]{1280, 720}, ExportSettings.Resolution.FHD_1080P), 1280, 720);
        is("as the film", FilmSize.capped(new int[]{2520, 1080}, ExportSettings.Resolution.ORIGINAL), 2520, 1080);
        is("1080p of a 21:9 film", FilmSize.capped(new int[]{2520, 1080}, ExportSettings.Resolution.FHD_1080P), 1920, 822);
        check("no size, no cap", FilmSize.capped(null, ExportSettings.Resolution.HD_720P) == null);
        // What is written on screen.
        check("1920 x 1080 is written with a real times sign", FilmSize.text(1920, 1080).equals("1920 \u00d7 1080"));
        check("names", FilmSize.name(1920, 1080).equals("Full HD") && FilmSize.name(1080, 1920).equals("Full HD")
                && FilmSize.name(1280, 720).equals("HD") && FilmSize.name(3840, 2160).equals("4K")
                && FilmSize.name(1440, 810).isEmpty() && FilmSize.name(1080, 1080).isEmpty());
        check("shapes", FilmSize.shape(1920, 1080).equals("16:9") && FilmSize.shape(1080, 1920).equals("9:16")
                && FilmSize.shape(854, 480).equals("16:9") && FilmSize.shape(1080, 1350).equals("4:5")
                && FilmSize.shape(2520, 1080).equals("21:9") && FilmSize.shape(1000, 776).isEmpty()
                && FilmSize.shape(0, 0).isEmpty());
        System.out.println(n - bad + " passed, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
