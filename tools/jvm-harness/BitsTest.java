import cc.joycreator.film.QuickSize;
import cc.joycreator.photo.StampWords;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** The words on a photo's stamp, and which size a camera films many frames a second in. See run-bits.sh. */
public class BitsTest {
    static int failed = 0, passed = 0;

    static void same(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
        if (ok) passed++; else failed++;
    }

    static String zone(String id, long when) { return StampWords.of("timestamp", "By", when, TimeZone.getTimeZone(id), false, "", null).substring(23); }

    static int pick(int w, int h, int... sizes) {
        List<int[]> all = new ArrayList<>();
        for (int i = 0; i < sizes.length; i += 2) all.add(new int[]{sizes[i], sizes[i + 1]});
        return QuickSize.pick(all, w, h);
    }

    public static void main(String[] a) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.MARCH, 5, 14, 7, 9);
        long t = c.getTimeInMillis();
        TimeZone here = TimeZone.getDefault();

        same("none", "", StampWords.of("no_watermark", "By <I>", t, here, true, "Words", "f/2"));
        same("who", "By <I>", StampWords.of("badge_fadcam", "By <I>", t, here, true, "", null));
        same("time", "05/Mar/2026 02:07:09 PM", StampWords.of("timestamp", "By <I>", t, null, true, null, ""));
        same("both", "By <I> - 05/Mar/2026 02:07:09 PM", StampWords.of("timestamp_fadcam", "By <I>", t, null, false, "  ", null));
        same("an unknown choice is both", "By <I> - 05/Mar/2026 02:07:09 PM", StampWords.of("", "By <I>", t, null, false, "", null));
        same("every line", "By <I> - 05/Mar/2026 02:07:09 PM GMT+5:30 (Asia/Kolkata)\nOne\nTwo\nf/2  ISO 100",
                StampWords.of("timestamp_fadcam", "By <I>", t, here, true, " One\nTwo ", "f/2  ISO 100"));
        same("whole hours", " GMT+1", zone("Europe/Amsterdam", t));
        same("summer time", " GMT+2", zone("Europe/Amsterdam", t + 120L * 86_400_000));
        same("none", " GMT+0", zone("UTC", t));
        same("west", " GMT-5", zone("America/New_York", t - 20L * 86_400_000));
        same("west with a half", " GMT-3:30", zone("America/St_Johns", t - 20L * 86_400_000));

        same("the one asked for", 1, pick(1280, 720, 1920, 1080, 1280, 720, 720, 480));
        same("the nearest", 0, pick(1900, 1000, 1920, 1080, 1280, 720, 720, 480));
        same("the first of equals", 0, pick(100, 100, 100, 90, 90, 100, 100, 110));
        same("the largest when none is asked for", 1, pick(0, 0, 1280, 720, 1920, 1080, 1080, 1920));
        same("half an ask is none", 1, pick(1280, 0, 1280, 720, 1920, 1080));
        same("nothing to choose from", -1, pick(1280, 720));

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
