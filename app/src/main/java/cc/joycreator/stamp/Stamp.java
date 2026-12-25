package cc.joycreator.stamp;

import android.content.Context;
import android.location.Location;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.gadgets.HeadingMath;
import com.fadcam.opengl.WatermarkInfoProvider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The words stamped on a film or a photo: the time, the place, the person's own line, and what the phone can tell (speed,
 * height, compass, noise, weather). One for all the cameras, so all of them say the same. What is not known is not made up.
 */
public final class Stamp implements WatermarkInfoProvider {

    private static final String UNKNOWN = "--";

    private final Context c;
    private final SharedPreferencesManager set;
    public final PlaceWatch place;
    private final Heading heading;
    private boolean seeking, awake;
    private String placeWords = "";
    private long placeAt = Long.MIN_VALUE / 2, gpsAt = Long.MIN_VALUE / 2;
    private boolean gps;

    public Stamp(@NonNull Context context) {
        c = context.getApplicationContext();
        set = SharedPreferencesManager.getInstance(c);
        place = new PlaceWatch(c);
        heading = new Heading(c);
    }

    // ---- its senses ----------------------------------------------------------------------------------

    /** Looks for the place, if anything stamped needs it; called again after the settings change. */
    public synchronized void seek() {
        seeking = set.isLocalisationEnabled() || set.isSpeedEnabled() || set.isAltitudeEnabled() || set.isAccuracyEnabled() || set.isWeatherEnabled();
        if (seeking || set.isLocationEmbeddingEnabled()) place.start(); else place.stop();      // (the film's own place tag asks here too)
    }

    /** Everything else too: the compass and the microphone. */
    public synchronized void wake() {
        seek();
        awake = true;
        heading.stop();
        if (set.isCompassEnabled()) heading.start();
        if (set.isNoiseEnabled()) RoomSound.hold(c, this); else RoomSound.drop(this);
    }

    /** A pause, or only the picture before a take: the place is still known when it goes on. */
    public synchronized void rest() {
        awake = false;
        heading.stop();
        RoomSound.drop(this);
    }

    public synchronized void stop() {
        rest();
        place.stop();
        seeking = false;
    }

    /** What a photo gets, waited for a little: it is taken only once. Not on the main thread. */
    @NonNull
    public static String once(@NonNull Context c) {
        Stamp s = new Stamp(c);
        s.wake();
        for (long end = SystemClock.elapsedRealtime() + 10_000; !s.ready() && SystemClock.elapsedRealtime() < end; ) SystemClock.sleep(100);
        String words = s.extras();
        s.stop();
        return words;
    }

    /** All there is to say has been found. */
    public synchronized boolean ready() {
        Location here = place.here();
        if (seeking && here == null && gpsOn()) return false;
        if (here != null && set.isWeatherEnabled() && PlaceNews.WEATHER.at(here).isEmpty()) return false;
        if (here != null && set.isLocalisationEnabled() && address() && PlaceNews.ADDRESS.at(here).isEmpty()) return false;
        return !awake || ((!set.isCompassEnabled() || !heading.any() || heading.degrees() >= 0) && (!set.isNoiseEnabled() || RoomSound.db() >= 0));
    }

    // ---- its words -----------------------------------------------------------------------------------

    @Override
    public synchronized String getWatermarkText() {
        String style = set.getWatermarkOption();
        String own = set.getWatermarkCustomText();
        own = own == null || own.isEmpty() ? "" : "\n" + own;
        String by = c.getString(R.string.watermark_captured_by);
        String head;
        if ("no_watermark".equals(style)) head = "";
        else if ("badge_fadcam".equals(style)) head = by + own;
        else head = ("timestamp".equals(style) ? "" : by + " - ") + time() + where() + own;
        return head + senses();
    }

    /** Without the time and the person's own line, which a photo gets elsewhere. */
    @NonNull
    public synchronized String extras() { return (where() + senses()).trim(); }

    private String time() {
        String now = new SimpleDateFormat("dd/MMM/yyyy hh:mm:ss a", Locale.ENGLISH).format(new Date());
        if (!set.isTimezoneEnabled()) return now;
        TimeZone here = TimeZone.getDefault();
        return now + " " + zone(here.getOffset(System.currentTimeMillis())) + ("gmt_name".equals(set.getTimezoneFormat()) ? " (" + here.getID() + ")" : "");
    }

    @NonNull
    static String zone(int offsetMs) {
        int min = Math.abs(offsetMs / 60_000);
        return "GMT" + (offsetMs < 0 ? "-" : "+") + min / 60 + (min % 60 == 0 ? "" : String.format(Locale.US, ":%02d", min % 60));
    }

    private boolean address() { return "address".equals(set.getWatermarkLocationFormat()); }

    private boolean gpsOn() {
        long now = SystemClock.elapsedRealtime();
        if (now - gpsAt >= 5000) {
            gps = place.gpsOn();
            gpsAt = now;
        }
        return gps;
    }

    /** As often as the person asked for, so a street is not swapped at every step. */
    private String where() {
        if (!set.isLocalisationEnabled()) return "";
        if (!gpsOn()) return "\nLocation: GPS is off" + (set.isUtmEnabled() ? "\nUTM: GPS is off" : "");
        long now = SystemClock.elapsedRealtime();
        if (!placeWords.isEmpty() && now - placeAt < set.getWatermarkUpdateInterval()) return placeWords;
        Location here = place.here();
        if (here == null) return placeWords = "";
        double lat = here.getLatitude(), lon = here.getLongitude();
        StringBuilder s = new StringBuilder(String.format(Locale.US, "\nLat: %.6f, Long: %.6f", lat, lon));
        boolean all = true;
        if (address()) {
            String street = PlaceNews.ADDRESS.at(here);
            if (street.isEmpty()) all = false; else s.append('\n').append(street);
        }
        String grid = set.isUtmEnabled() ? MapGrid.words(lat, lon) : "";
        if (!grid.isEmpty()) s.append('\n').append(grid);
        placeWords = s.toString();
        if (all) placeAt = now;             // the street is on its way: look again next time
        return placeWords;
    }

    private String senses() {
        StringBuilder s = new StringBuilder();
        Location here = seeking ? place.here() : null;
        float speed = place.speed();
        if (set.isSpeedEnabled()) line(s, "Speed", speed < 0 ? null : speed * 3.6, " km/h");
        if (set.isAltitudeEnabled()) line(s, "Alt", here == null || !here.hasAltitude() ? null : here.getAltitude(), "m");
        if (set.isAccuracyEnabled()) line(s, "Accuracy", here == null || !here.hasAccuracy() ? null : (double) here.getAccuracy(), "m");
        if (awake && set.isCompassEnabled()) {
            float to = heading.degrees() >= 0 ? heading.degrees() : heading.any() ? -1f : place.course();
            int deg = Math.round(to) % 360;
            s.append("\nCompass: ").append(to < 0 ? UNKNOWN : deg + "° " + HeadingMath.cardinal(deg));
        }
        float loud = RoomSound.db();
        if (awake && set.isNoiseEnabled() && loud >= 0) s.append("\nNoise: ").append(Math.round(loud)).append("dB");
        if (set.isWeatherEnabled() && here != null) {
            String sky = PlaceNews.WEATHER.at(here);
            if (!sky.isEmpty()) s.append('\n').append(sky);
        }
        return s.toString();
    }

    private void line(StringBuilder s, String what, Double much, String unit) {
        s.append('\n').append(what).append(": ");
        if (!gpsOn()) s.append("GPS is off");
        else s.append(much == null ? UNKNOWN : String.valueOf(Math.round(much))).append(unit);
    }
}
