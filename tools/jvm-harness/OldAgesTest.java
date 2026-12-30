import android.content.Context;

import com.fadcam.ui.library.LibraryFormat;
import com.fadcam.ui.lobby.LobbyAges;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * How old a thing is said to be on a Library card and in the lobby (12-29): "2h ago" within the year, the day alone for what
 * is older ("128mo ago" tells nobody anything) or dated ahead. It runs the app's own two methods, lifted out of their files.
 */
public class OldAgesTest {
    static int ok, bad;
    static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

    static void eq(String what, String want, String got) {
        if (want.equals(got)) ok++;
        else { bad++; System.out.println("FAIL " + what + ": want [" + want + "] got [" + got + "]"); }
    }

    static String day(long when) {
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(when));
    }

    static void both(String what, String want, long when) {
        eq("Library, " + what, want, LibraryFormat.ago(new Context(), when));
        eq("lobby, " + what, want, new LobbyAges().say(when));
    }

    public static void main(String[] a) {
        long now = System.currentTimeMillis() - 500;   // half a second over each mark, so the clock can't fall short of it

        // within the year: as before
        both("a moment", "just now", now - MINUTE);
        both("minutes", "2m ago", now - 2 * MINUTE);
        both("the last minute", "59m ago", now - 59 * MINUTE);
        both("an hour", "1h ago", now - HOUR);
        both("the last hour", "23h ago", now - 23 * HOUR);
        both("a day", "1d ago", now - DAY);
        both("the last day", "29d ago", now - 29 * DAY);
        both("a month", "1mo ago", now - 30 * DAY);
        both("eleven months", "11mo ago", now - 359 * DAY);

        // older: the day it was
        both("360 days", day(now - 360 * DAY), now - 360 * DAY);
        both("a year", day(now - 365 * DAY), now - 365 * DAY);
        both("ten years and a half", day(now - 3850 * DAY), now - 3850 * DAY);

        // dated ahead: a clock a few hours off is let pass, more than a day is not "just now"
        both("a clock a few hours ahead", "just now", now + 6 * HOUR);
        both("two days ahead", day(now + 2 * DAY), now + 2 * DAY);
        both("years ahead", day(now + 800 * DAY), now + 800 * DAY);

        // a file that gave no date has no age, and no day in 1970 either
        both("no date", "Date unknown", 0);

        // the item sheet's full date: the same words for no date, not "1 Jan 1970, 00:00"
        eq("item sheet, a date", "7 Jun 2016, 14:32", LibraryFormat.date(new Context(), 1465309920000L));
        eq("item sheet, no date", "Date unknown", LibraryFormat.date(new Context(), 0));
        eq("item sheet, a date of -1", "Date unknown", LibraryFormat.date(new Context(), -1));

        System.out.println("OldAges " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
