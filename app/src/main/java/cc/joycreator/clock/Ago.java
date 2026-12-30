package cc.joycreator.clock;

/**
 * How long ago a thing was, in words: "2h ago" within the year, where that says more than its date does. Older than that it
 * would count months ("128mo ago"), and of a day still to come (a clock set wrong) it would say "just now": then the date
 * alone is said. One rule for the Library's cards, the lobby and the Details sheet. Pure ({@code run-oldages.sh}).
 */
public final class Ago {

    private static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

    private Ago() {}

    /** The app's words by their number, as a Context or a Fragment gives them. */
    public interface Words { String of(int id, Object... n); }

    /** The date, asked for only when it is said. */
    public interface Day { String of(long when); }

    /** Whether "… ago" is said at all: up to 360 days back, and up to a day ahead. */
    public static boolean says(long when, long now) { return now - when < 360 * DAY && when - now <= DAY; }

    public static String say(long when, long now, Words w, Day day, int justNow, int minutes, int hours, int days, int months) {
        if (!says(when, now)) return day.of(when);
        long d = now - when;
        if (d < 2 * MINUTE) return w.of(justNow);
        if (d < HOUR) return w.of(minutes, (int) (d / MINUTE));
        if (d < DAY) return w.of(hours, (int) (d / HOUR));
        return d < 30 * DAY ? w.of(days, (int) (d / DAY)) : w.of(months, (int) (d / DAY / 30));
    }
}
