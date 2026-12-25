package cc.joycreator.stamp;

import android.location.Location;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.fadcam.FLog;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Something the web knows about a place: its weather (Open-Meteo) or its address (OpenStreetMap). Asked again only when
 * the phone has moved on or the news has grown old, one question at a time, and after no answer not at once.
 */
public final class PlaceNews {

    /** How the answer is read; null or "" = nothing in it. */
    interface Read { String words(JSONObject from) throws Exception; }

    @VisibleForTesting
    public interface Web { String get(String url) throws Exception; }

    private static final String TAG = "PlaceNews";
    private static final ExecutorService ASKING = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "place-news");
        t.setDaemon(true);
        return t;
    });
    @VisibleForTesting
    public static volatile Web web = PlaceNews::fetch;

    /** The weather is asked for the neighbourhood (about a kilometre), never for the exact spot. */
    public static final PlaceNews WEATHER = new PlaceNews(2, 3000, 10 * 60_000L, 60_000L, 60 * 60_000L,
            "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s&current=temperature_2m,weather_code,wind_speed_10m", j -> {
        JSONObject now = j.getJSONObject("current");
        return String.format(Locale.US, "%.0f°C %s\nWind: %.0f km/h", now.getDouble("temperature_2m"), sky(now.getInt("weather_code")),
                now.getDouble("wind_speed_10m")).replace("-0°", "0°");
    });
    /** OpenStreetMap asks for no more than one question a second: a moving car asks every ten. */
    public static final PlaceNews ADDRESS = new PlaceNews(5, 40, Long.MAX_VALUE, 10_000L, Long.MAX_VALUE,
            "https://nominatim.openstreetmap.org/reverse?format=json&lat=%s&lon=%s&zoom=18&addressdetails=0&accept-language=en",
            j -> withoutPostcode(j.optString("display_name")));

    private final int digits;
    private final float farM;
    private final long oldMs, waitMs, deadMs;
    private final String url;
    private final Read read;

    private boolean asking;
    private long askedAt = Long.MIN_VALUE / 2, heardAt;
    @Nullable private Location of;
    private String said = "";

    private PlaceNews(int digits, float farM, long oldMs, long waitMs, long deadMs, String url, Read read) {
        this.digits = digits;
        this.farM = farM;
        this.oldMs = oldMs;
        this.waitMs = waitMs;
        this.deadMs = deadMs;
        this.url = url;
        this.read = read;
    }

    /** What is known now, "" when nothing is; asks for better if it is time to. Never waits. */
    @NonNull
    public synchronized String at(@NonNull Location here) {
        long now = SystemClock.elapsedRealtime();
        boolean elsewhere = of == null || of.distanceTo(here) > farM;
        if (!asking && now - askedAt >= waitMs && (elsewhere || now - heardAt >= oldMs)) {
            asking = true;
            askedAt = now;
            Location about = new Location(here);
            String ask = String.format(Locale.US, url, round(here.getLatitude()), round(here.getLongitude()));
            ASKING.execute(() -> answer(about, ask));
        }
        // Far from where it was asked the old answer is wrong, not old.
        return of == null || of.distanceTo(here) > 10 * farM || now - heardAt >= deadMs ? "" : said;
    }

    private String round(double degrees) { return String.format(Locale.US, "%." + digits + "f", degrees); }

    private void answer(Location about, String ask) {
        String words = "";
        try {
            words = read.words(new JSONObject(web.get(ask)));
        } catch (Exception e) {
            FLog.d(TAG, "no answer: " + e.getClass().getSimpleName());       // (not the address asked: it holds the place)
        }
        synchronized (this) {
            asking = false;
            if (words == null || words.isEmpty()) return;
            said = words;
            of = about;
            heardAt = SystemClock.elapsedRealtime();
        }
    }

    @VisibleForTesting
    public synchronized void forget() {
        of = null;
        said = "";
        askedAt = Long.MIN_VALUE / 2;
    }

    private static String fetch(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestProperty("User-Agent", "JoyCreator/1.0 (video recorder)");
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) throw new java.io.IOException("answer " + c.getResponseCode());
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) > 0 && all.size() < 1 << 20; ) all.write(b, 0, n);
            }
            return all.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    /** The weather offices' own numbers (WMO 4677, as Open-Meteo sends them). */
    @VisibleForTesting
    @NonNull
    public static String sky(int code) {
        switch (code) {
            case 0: return "Clear";
            case 1: case 2: case 3: return "Cloudy";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: case 56: case 57: return "Drizzle";
            case 61: case 63: case 65: case 66: case 67: return "Rain";
            case 71: case 73: case 75: case 77: return "Snow";
            case 80: case 81: case 82: return "Rain Showers";
            case 85: case 86: return "Snow Showers";
            case 95: case 96: case 99: return "Thunderstorm";
            default: return "";
        }
    }

    /** "12, High Street, Town, 90210, Country" without its number of five. */
    private static String withoutPostcode(String address) {
        StringBuilder out = new StringBuilder();
        for (String part : address.split(",")) {
            String p = part.trim();
            if (p.isEmpty() || p.matches("\\d{4,6}")) continue;
            out.append(out.length() == 0 ? "" : ", ").append(p);
        }
        return out.toString();
    }
}
