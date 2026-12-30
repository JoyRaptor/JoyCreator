import cc.joycreator.files.FilePickRules;
import cc.joycreator.files.FilePickRules.Found;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The plain rules of choosing files for a room. Run with tools/files-tests/run.sh. */
public final class FilePickRulesTest {
    private static int checks;

    private static void same(Object want, Object got, String what) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got))) {
            throw new AssertionError(what + ": wanted " + want + " but got " + got);
        }
    }

    private static List<String> names(List<Found> all) {
        List<String> out = new ArrayList<>();
        for (Found f : all) out.add(f.name);
        return out;
    }

    public static void main(String[] args) {
        // Kinds: the explorer's words in, Android's types out.
        same("[video/*]", Arrays.toString(FilePickRules.mimes(new String[] {"video"})), "films");
        same("[video/*, image/*, audio/*]",
                Arrays.toString(FilePickRules.mimes(new String[] {" Video", "picture", "music", "video", null})), "three kinds, each once");
        same("[*/*]", Arrays.toString(FilePickRules.mimes(null)), "nothing asked is everything");
        same("[*/*]", Arrays.toString(FilePickRules.mimes(new String[] {"brush", ""})), "words we do not know are everything");
        same("video/*", FilePickRules.systemType(new String[] {"video"}), "one kind for Android's chooser");
        same("*/*", FilePickRules.systemType(new String[] {"video", "picture"}), "several kinds for Android's chooser");
        same("video", FilePickRules.kindOf("Holiday.MP4"), "a film by its name");
        same("picture", FilePickRules.kindOf("a.b.JPEG"), "a picture by its name");
        same("music", FilePickRules.kindOf("song.m4a"), "sound by its name");
        same("other", FilePickRules.kindOf("letter.txt"), "anything else");
        same("other", FilePickRules.kindOf(null), "no name");

        // What is shown: asked kinds only, nothing hidden or empty, once each, newest first.
        List<Found> all = Arrays.asList(
                new Found("content://m/1", "old.mp4", 10, 100, 61_000),
                new Found("content://m/2", "new.mp4", 10, 300, 0),
                new Found("content://m/3", "picture.png", 10, 400, 0),
                new Found("content://m/4", ".hidden.mp4", 10, 500, 0),
                new Found("content://m/5", "empty.mp4", 0, 600, 0),
                new Found("content://m/2", "new.mp4", 10, 300, 0),
                new Found("content://m/6", "b same time.mp4", 10, 200, 0),
                new Found("content://m/7", "A same time.mov", 10, 200, 0),
                new Found("", "no address.mp4", 10, 700, 0),
                new Found("content://m/8", "odd 日本語 🎨 'name'.mp4", 10, 250, 0),
                null);
        same("[new.mp4, odd 日本語 🎨 'name'.mp4, A same time.mov, b same time.mp4, old.mp4]",
                names(FilePickRules.shown(all, new String[] {"video"})), "films, newest first");
        same("[picture.png, new.mp4, odd 日本語 🎨 'name'.mp4, A same time.mov, b same time.mp4, old.mp4]",
                names(FilePickRules.shown(all, new String[] {"video", "picture"})), "films and pictures");
        same(6, FilePickRules.shown(all, null).size(), "every kind");
        same("[]", FilePickRules.shown(null, null), "nothing there");
        same("[]", FilePickRules.shown(new ArrayList<>(), new String[] {"video"}), "an empty folder");
        // A hundred thousand are sorted without trouble, and the same list twice gives the same order.
        List<Found> many = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) many.add(new Found("content://m/" + i, "film " + i + ".mp4", 1, i % 977, 0));
        List<Found> first = FilePickRules.shown(many, new String[] {"video"});
        same(100_000, first.size(), "a hundred thousand films");
        same(976L, first.get(0).at, "the newest leads");
        same(names(first).subList(0, 50), names(FilePickRules.shown(many, new String[] {"video"})).subList(0, 50), "the order holds");

        // Taps: his order is kept, a second tap takes one out, one only when not many.
        List<String> chosen = new ArrayList<>();
        for (String tap : new String[] {"c", "a", "b", "a", "d"}) chosen = FilePickRules.tapped(chosen, tap, true);
        same("[c, b, d]", chosen, "taps with many");
        List<String> one = new ArrayList<>();
        for (String tap : new String[] {"c", "a"}) one = FilePickRules.tapped(one, tap, false);
        same("[a]", one, "taps with one only");
        same("[]", FilePickRules.tapped(one, "a", false), "a second tap takes it out");
        same("[a]", FilePickRules.tapped(one, null, false), "a tap on nothing");
        same("[x]", FilePickRules.tapped(null, "x", true), "the first tap");

        // The answer a room gets.
        same("[c, b, d]", FilePickRules.answer(Arrays.asList("c", "b", "c", "", null, "d"), true), "his order, nothing twice");
        same("[c]", FilePickRules.answer(Arrays.asList("c", "b"), false), "one only");
        same("[]", FilePickRules.answer(null, true), "closed without choosing");
        same("[]", FilePickRules.answer(new ArrayList<>(), false), "nothing chosen");

        // Lengths as a person reads them.
        same("", FilePickRules.length(0), "not known");
        same("0:07", FilePickRules.length(7_000), "seconds");
        same("1:05", FilePickRules.length(65_400), "minutes");
        same("1:02:03", FilePickRules.length(3_723_000), "hours");
        same("1:00", FilePickRules.length(59_600), "rounded to the second");

        // Shapes from the phone's library: turned films are tall.
        same(String.valueOf(1920f / 1080f), FilePickRules.ratio(1920, 1080, 0), "as stored");
        same(String.valueOf(1080f / 1920f), FilePickRules.ratio(1920, 1080, 90), "turned a quarter");
        same(String.valueOf(1080f / 1920f), FilePickRules.ratio(1920, 1080, 270), "turned three quarters");
        same(String.valueOf(1920f / 1080f), FilePickRules.ratio(1920, 1080, 180), "upside down");
        same(String.valueOf(1080f / 1920f), FilePickRules.ratio(1920, 1080, -90), "turned the other way");
        same("0.0", FilePickRules.ratio(0, 1080, 0), "not known");
        same("0.0", new Found("u", "a.mp4", 1, 1, 1, Float.NaN).ratio, "nonsense is not known");
        same("1.5", new Found("u", "a.mp4", 1, 1, 1, 1.5f).ratio, "a shape is kept");
        same("Joybot says hello", FilePickRules.title("Joybot says hello.mp4"), "a name without its ending");
        same("a.b", FilePickRules.title("a.b.mov"), "only the last ending goes");
        same(".hidden", FilePickRules.title(".hidden"), "a name that is all ending stays");
        // Names a camera gave by number, and how long ago a film was made.
        same(true, FilePickRules.byNumber("VID_20261229_111800"), "a camera's name");
        same(true, FilePickRules.byNumber("screen-20261229-111800"), "a recorder's name");
        same(false, FilePickRules.byNumber("Joybot says hello"), "a name of words");
        same(false, FilePickRules.byNumber("take 1234567"), "seven digits are not a number name");
        same(false, FilePickRules.byNumber("2026 12 29 11"), "digits apart are not eight in a row");
        same(false, FilePickRules.byNumber(null), "no name");
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC"), plus9 = java.util.TimeZone.getTimeZone("GMT+09:00");
        long day = 86_400_000L, noon = 20_816L * day + day / 2;   // 2026-12-29 12:00 UTC
        same(FilePickRules.TODAY, FilePickRules.day(noon - 11 * 3_600_000L, noon, utc), "this morning");
        same(FilePickRules.TODAY, FilePickRules.day(noon + day, noon, utc), "a clock that runs ahead counts as today");
        same(FilePickRules.YESTERDAY, FilePickRules.day(noon - 13 * 3_600_000L, noon, utc), "late last night is yesterday");
        same(FilePickRules.TODAY, FilePickRules.day(noon - 13 * 3_600_000L, noon, plus9), "but today where the day began earlier");
        same(FilePickRules.THIS_WEEK, FilePickRules.day(noon - 6 * day, noon, utc), "six days ago has its weekday");
        same(FilePickRules.THIS_YEAR, FilePickRules.day(noon - 7 * day, noon, utc), "a week ago has its date");
        same(FilePickRules.OLDER, FilePickRules.day(noon - 400 * day, noon, utc), "last year has its year");
        same(2, FilePickRules.number(Arrays.asList("c", "b", "d"), "b"), "the number of a chosen film");
        same(0, FilePickRules.number(Arrays.asList("c"), "x"), "not chosen");
        same(0, FilePickRules.number(null, "x"), "nothing chosen");

        System.out.println("FilePickRulesTest: " + checks + " checks pass");
    }
}
