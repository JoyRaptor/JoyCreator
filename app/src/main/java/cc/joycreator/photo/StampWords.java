package cc.joycreator.photo;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** The words stamped on a photo, a line for each thing: as the film stamp has them. Plain Java. */
public final class StampWords {

    private StampWords() { }

    /**
     * @param option     what the person chose to stamp ("no_watermark", "badge_fadcam", "timestamp"; anything else is both)
     * @param badge      who made it, "" for no stamp
     * @param zone       null leaves the time zone out
     * @param zoneByName the zone's name after its hours
     * @param own        the person's words
     * @param more       what the camera adds
     */
    public static String of(String option, String badge, long when, TimeZone zone, boolean zoneByName, String own, String more) {
        if ("no_watermark".equals(option)) return "";
        String time = new SimpleDateFormat("dd/MMM/yyyy hh:mm:ss a", Locale.ENGLISH).format(new Date(when)) + (zone == null ? "" : zone(zone, when, zoneByName));
        StringBuilder all = new StringBuilder("badge_fadcam".equals(option) ? badge : "timestamp".equals(option) ? time : badge + " - " + time);
        if (own != null && !own.trim().isEmpty()) all.append('\n').append(own.trim());
        if (more != null && !more.isEmpty()) all.append('\n').append(more);
        return all.toString();
    }

    private static String zone(TimeZone zone, long when, boolean byName) {
        int minutes = zone.getOffset(when) / 60_000, size = Math.abs(minutes);
        return " GMT" + (minutes < 0 ? "-" : "+") + size / 60 + (size % 60 == 0 ? "" : String.format(Locale.ENGLISH, ":%02d", size % 60))
                + (byName ? " (" + zone.getID() + ")" : "");
    }
}
