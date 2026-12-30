import com.fadcam.ui.library.DetailsFacts;

/** What the Details sheet reads out of FFprobe's answer, and how it writes it (FR1-f, 12-23). */
public class DetailsFactsTest {
    static int ok, bad;

    static void eq(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) ok++;
        else { bad++; System.out.println("FAIL " + what + ": want [" + want + "] got [" + got + "]"); }
    }

    static String film(String video, String formatTags) {
        return "{\"streams\":[{\"codec_type\":\"video\",\"codec_name\":\"h264\"," + video + "},"
                + "{\"codec_type\":\"audio\",\"codec_name\":\"aac\",\"channels\":2,\"sample_rate\":\"48000\"}],"
                + "\"format\":{\"duration\":\"14.034\",\"bit_rate\":\"12412000\",\"tags\":{" + formatTags + "}}}";
    }

    static String sound(String codec, int rate, String bits) {
        return "{\"streams\":[{\"codec_type\":\"audio\",\"codec_name\":\"" + codec + "\",\"channels\":1,\"sample_rate\":\"" + rate
                + "\"}],\"format\":{\"duration\":\"2.5\",\"bit_rate\":\"" + bits + "\"}}";
    }

    /** Files at the edges (12-29): what a file says badly or barely is left out, never written as a wrong number. */
    static void edges() {
        // a picture whose place is written as nought over nought: the reader hands that on as "not a number"
        DetailsFacts p = new DetailsFacts();
        eq("a place that is no number is no place", false, p.place(Double.NaN, Double.NaN));
        eq("and nothing is written for it", "", p.coordinates());
        p = new DetailsFacts();
        eq("half a place is no place", false, p.place(48.2, Double.NaN));

        // an icon, a sprite: too small for megapixels
        p = new DetailsFacts();
        p.width = 64; p.height = 64;
        eq("a tiny picture has no megapixels, not 0", "", p.sizeName(true));
        p.width = 100; p.height = 100;
        eq("the smallest that has", "0.01 MP", p.sizeName(true));

        // one still picture under three minutes of sound
        DetailsFacts f = DetailsFacts.ofProbe(film("\"width\":1280,\"height\":720,\"avg_frame_rate\":\"1/180\"", ""));
        eq("a film of one still has no speed, not 0", "", f.speed());
        f = DetailsFacts.ofProbe(film("\"width\":1280,\"height\":720,\"avg_frame_rate\":\"1/2\"", ""));
        eq("a slow film", "0.5", f.speed());

        // a voice note of an older phone
        f = DetailsFacts.ofProbe(sound("amr_nb", 8000, "12200"));
        eq("a voice note's kind", "AMR 8 kHz 12 kbps", f.sound + " " + f.pitch() + " " + f.rate());
        f = DetailsFacts.ofProbe(sound("amr_wb", 16000, "23850"));
        eq("the wide one", "AMR-WB", f.sound);
        f = DetailsFacts.ofProbe(sound("pcm_s16le", 22050, "352800"));
        eq("22050 is 22.05", "22.05 kHz", f.pitch());
        f = DetailsFacts.ofProbe(sound("pcm_u8", 11025, "88200"));
        eq("11025 is 11.025", "11.025 kHz", f.pitch());
        f = DetailsFacts.ofProbe(sound("mp3", 44100, "999800"));
        eq("a thousand kbps is 1 Mbps", "1 Mbps", f.rate());

        // a date that is none
        f = DetailsFacts.ofProbe(film("\"width\":720,\"height\":1280", "\"creation_time\":\"2026-13-45T99:99:99.000000Z\""));
        eq("month 13 is no date", 0, f.filmedMs);
        f = DetailsFacts.ofProbe(film("\"width\":720,\"height\":1280", "\"creation_time\":\"2026-00-00T00:00:00.000000Z\""));
        eq("month 0 is no date", 0, f.filmedMs);
    }

    /** What the sheet itself made of them (12-29). */
    static void sheet() {
        // a sound effect of under a second
        DetailsFacts f = DetailsFacts.ofProbe("{\"streams\":[{\"codec_type\":\"audio\",\"codec_name\":\"pcm_s16le\",\"channels\":1,"
                + "\"sample_rate\":\"44100\"}],\"format\":{\"duration\":\"0.437\",\"bit_rate\":\"705600\"}}");
        eq("under a second is not 0:00", "0:00.4", f.length());
        f.durationMs = 40;
        eq("nor is a click", "0:00.1", f.length());
        f.durationMs = 1000;
        eq("a second", "0:01", f.length());
        f.durationMs = 36_753_400L;
        eq("ten hours", "10:12:33", f.length());
        f.durationMs = 0;
        eq("not known", "", f.length());

        // "ago" under a date: said for this year, not as "128mo ago" under a date ten years old, nor "just now" under one to come
        long now = 1798034531000L, day = 86_400_000L;
        eq("an hour old", true, DetailsFacts.saysAgo(now - day / 24, now));
        eq("eleven months old", true, DetailsFacts.saysAgo(now - 340 * day, now));
        eq("a year old: the date says it", false, DetailsFacts.saysAgo(now - 365 * day, now));
        eq("ten years old", false, DetailsFacts.saysAgo(now - 3650 * day, now));
        eq("a clock a few hours ahead", true, DetailsFacts.saysAgo(now + day / 4, now));
        eq("a date years ahead is not just now", false, DetailsFacts.saysAgo(now + 800 * day, now));

        // Copy all: the marks that stand for "nothing" or "still reading" are for the eye
        eq("a line", "Picture: 1080 × 1920, H.264, 30 fps\n", DetailsFacts.copied("Picture", "1080 × 1920, H.264", "30 fps"));
        eq("no dash after the words", "Picture: This file won't open\n", DetailsFacts.copied("Picture", "This file won't open", "–"));
        eq("a length not known is left out", "", DetailsFacts.copied("Length", "–"));
        eq("so is a line still being read", "", DetailsFacts.copied("Size", "…"));
        eq("and one with nothing", "", DetailsFacts.copied("Camera", "", null));

        // a photo's own date
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        eq("a photo's date", 1798034531000L, DetailsFacts.whenPhoto("2026:12:23 14:02:11", utc));
        eq("on the camera's clock", 1798034531000L - 3_600_000L, DetailsFacts.whenPhoto("2026:12:23 14:02:11", java.util.TimeZone.getTimeZone("GMT+01:00")));
        eq("only the year is no day", 0, DetailsFacts.whenPhoto("2019:00:00 00:00:00", utc));
        eq("blank, as cameras without a clock write it", 0, DetailsFacts.whenPhoto("    :  :     :  :  ", utc));
        eq("none", 0, DetailsFacts.whenPhoto(null, utc));
    }

    static long filmed(String date) {
        return DetailsFacts.ofProbe(film("\"width\":720,\"height\":1280", "\"creation_time\":\"" + date + "\"")).filmedMs;
    }

    /** Android's own reader's way of writing it; the method is the sheet's alone. */
    static long filmedShort(String date) {
        try {
            java.lang.reflect.Method m = DetailsFacts.class.getDeclaredMethod("whenShort", String.class);
            m.setAccessible(true);
            return (Long) m.invoke(null, date);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** A film's date as cameras write it (12-29): the hour is the clock's where it was filmed, and what follows says which. */
    static void zones() {
        long noon = 1796551920000L, hour = 3_600_000L;   // 6 December 2026, 10:12:00 UTC
        eq("Z", noon, filmed("2026-12-06T10:12:00Z"));
        eq("Z after a fraction", noon, filmed("2026-12-06T10:12:00.000000Z"));
        eq("+0100", noon - hour, filmed("2026-12-06T10:12:00+0100"));
        eq("+01:00", noon - hour, filmed("2026-12-06T10:12:00+01:00"));
        eq("+01", noon - hour, filmed("2026-12-06T10:12:00+01"));
        eq("-0800", noon + 8 * hour, filmed("2026-12-06T10:12:00-0800"));
        eq("half an hour more: India", noon - 5 * hour - hour / 2, filmed("2026-12-06T10:12:00+05:30"));
        eq("after a fraction", noon - hour, filmed("2026-12-06T10:12:00.250+0100"));
        eq("with spaces", noon + 8 * hour, filmed("2026-12-06 10:12:00 -0800"));
        eq("over midnight", noon + 24 * hour, filmed("2026-12-06T22:12:00-1200"));

        // none said: UTC, as the film's own clock is kept by the format's rule and as FFprobe wrote it for years without the Z
        eq("no zone", noon, filmed("2026-12-06T10:12:00"));
        eq("no zone after a fraction", noon, filmed("2026-12-06 10:12:00.000"));
        eq("a zone that is none", noon, filmed("2026-12-06T10:12:00+9900"));
        eq("nor is this", noon, filmed("2026-12-06T10:12:00 somewhere"));

        // the same from Android's own reader
        eq("short, Z", noon, filmedShort("20261206T101200.000Z"));
        eq("short, +0100", noon - hour, filmedShort("20261206T101200+0100"));
        eq("short, -08:00 after a fraction", noon + 8 * hour, filmedShort("20261206T101200.000-08:00"));
        eq("short, no zone", noon, filmedShort("20261206T101200"));

        eq("1904 with a zone is still no date", 0, filmed("1904-01-01T01:00:00+0100"));
    }

    static long withTags(String formatTags) {
        return DetailsFacts.ofProbe(film("\"width\":1920,\"height\":1080", formatTags)).filmedMs;
    }

    /**
     * An iPhone's film carries two dates (12-29): creation_time, in UTC, which a program that copies or exports the film
     * often sets anew, and Apple's own creation date, on the clock of the place it was filmed, with its zone. The one that
     * names its zone is the better witness of when it was filmed, and wins.
     */
    static void appleDate() {
        String utc = "\"creation_time\":\"2024-06-15T12:23:45.000000Z\"", apple = "\"com.apple.quicktime.creationdate\":\"2024-06-15T14:23:45+0200\"";
        long filmed = 1718454225000L;
        eq("an iPhone's film, both dates, the same moment", filmed, withTags(utc + "," + apple + ",\"com.apple.quicktime.make\":\"Apple\""));
        eq("Apple's date alone", filmed, withTags(apple));
        eq("the plain date alone, as before", filmed, withTags(utc));
        eq("an exported copy: the plain date is the export's, Apple's is still the filming", filmed,
                withTags("\"creation_time\":\"2025-01-03T09:00:00.000000Z\"," + apple));
        eq("the same, the tags the other way round", filmed, withTags(apple + ",\"creation_time\":\"2025-01-03T09:00:00.000000Z\""));
        eq("a zone behind, with a half hour", 1699184730000L, withTags("\"com.apple.quicktime.creationdate\":\"2023-11-05T08:15:30-0330\""));
        eq("a zone far ahead: the day before in UTC", 1704022200000L, withTags("\"com.apple.quicktime.creationdate\":\"2024-01-01T00:30:00+1300\""));
        eq("Apple's date that is none: the plain one counts", filmed, withTags(utc + ",\"com.apple.quicktime.creationdate\":\"0000-00-00T00:00:00+0000\""));
        eq("Apple's date empty: the plain one counts", filmed, withTags(utc + ",\"com.apple.quicktime.creationdate\":\"\""));
        // the plain date in a track's notes, Apple's in the file's
        DetailsFacts f = DetailsFacts.ofProbe("{\"streams\":[{\"codec_type\":\"video\",\"codec_name\":\"hevc\",\"width\":1920,\"height\":1080,"
                + "\"tags\":{\"creation_time\":\"2025-01-03T09:00:00.000000Z\"}}],\"format\":{\"duration\":\"3.2\",\"tags\":{" + apple + "}}}");
        eq("the plain date on a track, Apple's on the file", filmed, f.filmedMs);
        f = DetailsFacts.ofProbe("{\"streams\":[{\"codec_type\":\"video\",\"codec_name\":\"hevc\",\"width\":1920,\"height\":1080,"
                + "\"tags\":{" + apple + "}}],\"format\":{\"duration\":\"3.2\",\"tags\":{\"creation_time\":\"2025-01-03T09:00:00.000000Z\"}}}");
        eq("Apple's on a track, the plain date on the file", filmed, f.filmedMs);
    }

    /** Three parts of a place as a photo holds them: eight bytes each, the number above the line and the one below. */
    static byte[] parts(boolean bigEnd, int... numbers) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(numbers.length * 4)
                .order(bigEnd ? java.nio.ByteOrder.BIG_ENDIAN : java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int n : numbers) b.putInt(n);
        return b.array();
    }

    static boolean overNought(byte[] parts) {
        try {
            return (Boolean) DetailsFacts.class.getMethod("overNought", byte[].class).invoke(null, (Object) parts);
        } catch (ReflectiveOperationException e) {
            return false;   // the sheet does not look yet
        }
    }

    /**
     * A part of a place written over nought is no number (12-29). The phone's readers turn it into nought and hand on a
     * place: seen on the emulator, run 52659129506, "N 0/0,0/0,0/0 E 11/1,34/1,0/1" stood in the Details as
     * "Gabon, 0.000000, 11.566667", with a map to open. The file's own bytes still say it.
     */
    static void placesOverNought() {
        for (boolean bigEnd : new boolean[]{false, true}) {
            String how = bigEnd ? " (big end first)" : " (small end first)";
            eq("48 deg 8 min 0 sec is a number" + how, false, overNought(parts(bigEnd, 48, 1, 8, 1, 0, 1)));
            eq("nought itself is a number" + how, false, overNought(parts(bigEnd, 0, 1, 0, 1, 0, 1)));
            eq("seconds in hundredths" + how, false, overNought(parts(bigEnd, 48, 1, 8, 1, 2793, 100)));
            eq("nought over nought, all three" + how, true, overNought(parts(bigEnd, 0, 0, 0, 0, 0, 0)));
            eq("degrees over nought" + how, true, overNought(parts(bigEnd, 48, 0, 8, 1, 0, 1)));
            eq("minutes over nought" + how, true, overNought(parts(bigEnd, 48, 1, 8, 0, 0, 1)));
            eq("seconds over nought" + how, true, overNought(parts(bigEnd, 48, 1, 8, 1, 0, 0)));
            eq("a large number below the line is not nought" + how, false, overNought(parts(bigEnd, 48, 16777216, 8, 256, 0, 65536)));
        }
        eq("no such note in the file", false, overNought(null));
        eq("a note cut short says nothing", false, overNought(new byte[]{1, 0, 0}));
    }

    public static void main(String[] a) {
        appleDate();
        placesOverNought();
        // a phone held upright: the file is 1920 wide and says "turn me"; the sheet FadCam had called this 1920 x 1080
        DetailsFacts f = DetailsFacts.ofProbe(film("\"width\":1920,\"height\":1080,\"avg_frame_rate\":\"30000/1001\","
                + "\"side_data_list\":[{\"side_data_type\":\"Display Matrix\",\"rotation\":-90}]",
                "\"creation_time\":\"2026-12-23T14:02:11.000000Z\",\"location\":\"+40.7128-074.0060/\""));
        eq("upright", "1080 × 1920", f.pixels());
        eq("size name", "1080p", f.sizeName(false));
        eq("speed", "29.97", f.speed());
        eq("length", 14034, f.durationMs);
        eq("rate", "12.4 Mbps", f.rate());
        eq("codec", "H.264", f.picture);
        eq("sound", "AAC 2 48 kHz", f.sound + " " + f.channels + " " + f.pitch());
        eq("filmed", 1798034531000L, f.filmedMs);
        eq("place", "40.712800, -74.006000", f.coordinates());

        f = DetailsFacts.ofProbe(film("\"width\":3840,\"height\":2160,\"avg_frame_rate\":\"0/0\",\"r_frame_rate\":\"60/1\","
                + "\"tags\":{\"rotate\":\"180\"}", "\"creation_time\":\"1904-01-01T00:00:00.000000Z\",\"location\":\"+0.0000+0.0000/\""));
        eq("4K", "4K", f.sizeName(false));
        eq("upside down is not sideways", "3840 × 2160", f.pixels());
        eq("second-best speed", "60", f.speed());
        eq("1904 is no date", 0, f.filmedMs);
        eq("0,0 is no place", "", f.coordinates());

        f = DetailsFacts.ofProbe(film("\"width\":720,\"height\":1280,\"avg_frame_rate\":\"2999/100\"", ""));
        eq("29.99 is 30", "30", f.speed());
        eq("no tags", "0 false", f.filmedMs + " " + f.hasPlace);

        // a song with cover art is a sound
        f = DetailsFacts.ofProbe("{\"streams\":[{\"codec_type\":\"video\",\"codec_name\":\"mjpeg\",\"width\":600,\"height\":600,"
                + "\"disposition\":{\"attached_pic\":1}},{\"codec_type\":\"audio\",\"codec_name\":\"mp3\",\"channels\":1,"
                + "\"sample_rate\":\"44100\"}],\"format\":{\"duration\":\"201.5\",\"bit_rate\":\"128000\"}}");
        eq("cover", "false true", f.hasPicture + " " + f.hasSound);
        eq("song", "MP3 44.1 kHz 128 kbps", f.sound + " " + f.pitch() + " " + f.rate());
        eq("no pixels", "", f.pixels());

        // no sound; numbers missing or nonsense: said to be unknown, never made up
        f = DetailsFacts.ofProbe("{\"streams\":[{\"codec_type\":\"video\",\"width\":\"N/A\"}],\"format\":{\"duration\":\"N/A\"}}");
        eq("nothing known", "0|||||false", f.durationMs + "|" + f.pixels() + "|" + f.speed() + "|" + f.rate() + "|" + f.picture + "|" + f.hasSound);
        eq("not JSON", null, DetailsFacts.ofProbe("oops"));
        eq("empty", null, DetailsFacts.ofProbe("{}"));

        DetailsFacts p = new DetailsFacts();
        p.width = 4000; p.height = 3000;
        eq("photo", "12 MP", p.sizeName(true));
        p.width = 640; p.height = 480;
        eq("small photo", "0.31 MP", p.sizeName(true));
        eq("off the globe", false, p.place(91, 10));

        eq("folders", "Phone › Joy Creator › Clips", DetailsFacts.folders("/storage/emulated/0/Joy Creator/Clips/x.mp4", "Phone", "Card", "Own"));
        eq("top", "Phone", DetailsFacts.folders("/storage/emulated/0/x.mp4", "Phone", "Card", "Own"));
        eq("card", "Card › DCIM", DetailsFacts.folders("/storage/1A2B-3C4D/DCIM/x.mp4", "Phone", "Card", "Own"));
        eq("the app's own", "Own › Faditor", DetailsFacts.folders("/storage/emulated/0/Android/data/a.b/files/FadCam/Faditor/x.mp4", "Phone", "Card", "Own"));
        eq("loose in it", "Own", DetailsFacts.folders("/storage/emulated/0/Android/data/a.b/files/Joy Creator/x.mp4", "Phone", "Card", "Own"));
        eq("another app's link", "", DetailsFacts.folders("content://media/external/video/media/7", "Phone", "Card", "Own"));

        edges();
        sheet();
        zones();

        System.out.println("DetailsFacts " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
