package cc.joycreator.stamp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What is stamped on a film is true: the right square of the map, the right street and weather, and "--" for the unknown. */
@RunWith(AndroidJUnit4.class)
public class StampTest {

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final SharedPreferencesManager set = SharedPreferencesManager.getInstance(app);
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private Map<String, ?> before;
    private PlaceNews.Web web;
    private volatile String answer = "";

    @Before public void aside() {
        before = new HashMap<>(set.sharedPreferences.getAll());
        web = PlaceNews.web;
        PlaceNews.WEATHER.forget();
        PlaceNews.ADDRESS.forget();
        PlaceNews.web = url -> {
            asked.add(url);
            if (answer.isEmpty()) throw new java.io.IOException("no network");
            return answer;
        };
    }

    @SuppressWarnings("unchecked")
    @After public void back() {
        PlaceNews.web = web;
        PlaceNews.WEATHER.forget();
        PlaceNews.ADDRESS.forget();
        SharedPreferences.Editor e = set.sharedPreferences.edit().clear();
        for (Map.Entry<String, ?> one : before.entrySet()) {
            Object v = one.getValue();
            String k = one.getKey();
            if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) e.putInt(k, (Integer) v);
            else if (v instanceof Long) e.putLong(k, (Long) v);
            else if (v instanceof Float) e.putFloat(k, (Float) v);
            else if (v instanceof String) e.putString(k, (String) v);
            else if (v instanceof java.util.Set) e.putStringSet(k, (java.util.Set<String>) v);
        }
        e.commit();
    }

    private static Location at(double lat, double lon, long agoMs) {
        Location l = new Location("gps");
        l.setLatitude(lat);
        l.setLongitude(lon);
        l.setAccuracy(5);
        l.setTime(System.currentTimeMillis() - agoMs);
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - agoMs * 1_000_000L);
        return l;
    }

    // ---- the map grid -----------------------------------------------------------------------------------

    /** On a zone's middle line the metres north are the length of the meridian, which geodesists have in tables. */
    @Test public void theMapGridIsTheMapmakers() {
        double[] mid = MapGrid.of(45, 3);
        assertArrayEquals(new double[]{31, 500_000, 0.9996 * 4_984_944.378}, mid, 0.01);
        assertArrayEquals(new double[]{31, 500_000, 0}, MapGrid.of(0, 3), 0.001);
        assertArrayEquals("the equator's own width: zone edge", new double[]{31, 166_021.443, 0}, MapGrid.of(0, 0), 0.01);
        double[] tower = MapGrid.of(48.8582, 2.2945);
        assertArrayEquals("the Eiffel Tower", new double[]{31, 448_252, 5_411_933}, tower, 1);
        double[] south = MapGrid.of(-33.8568, 151.2153);
        assertEquals("Sydney", 56, south[0], 0);
        assertTrue("counted down from ten million: " + south[2], south[2] > 6_200_000 && south[2] < 6_300_000);
        assertEquals("west of Norway", 32, MapGrid.of(60, 4)[0], 0);
        assertEquals("Svalbard", 33, MapGrid.of(78, 15)[0], 0);
        assertEquals("the date line, from both sides", 1, MapGrid.of(0, 180)[0], 0);
        assertNull("no grid at the poles", MapGrid.of(88, 0));
        assertEquals("", MapGrid.words(-85, 0));
        assertEquals("UTM Zone 31N - 448,252m E, 5,411,933m N", MapGrid.words(48.8582, 2.2945));
    }

    // ---- the place --------------------------------------------------------------------------------------

    @Test public void speedAndCourseFromTwoPlaces() {
        PlaceWatch w = new PlaceWatch(app);
        assertNull(w.here());
        assertTrue("unknown, not nought", w.speed() < 0);
        w.onLocationChanged(at(50, 8, 4000));
        w.onLocationChanged(at(50, 7.9990, 2000));         // 71.7 m west in two seconds
        assertEquals(35.8, w.speed(), 0.5);
        assertEquals("west", 270, w.course(), 1);
        w.onLocationChanged(at(50, 7.9990, 0));
        assertEquals("and stands", 0, w.speed(), 0.01);

        Location rough = at(50.01, 8, 0);
        rough.setAccuracy(900);
        w.onLocationChanged(rough);
        assertEquals("a mast's guess does not move it", 50, w.here().getLatitude(), 0.0001);
        w.forget();
        w.onLocationChanged(at(50, 8, 3_600_000));
        assertNull("an hour old is not here", w.here());
    }

    // ---- what the web says --------------------------------------------------------------------------------

    private String wait(PlaceNews of, Location here) {
        of.at(here);
        SystemClock.sleep(500);
        return of.at(here);
    }

    @Test public void theWeatherWithoutTheExactSpot() {
        Location here = at(48.858244, 2.294516, 0);
        assertEquals("", wait(PlaceNews.WEATHER, here));
        for (int i = 0; i < 20; i++) PlaceNews.WEATHER.at(here);
        SystemClock.sleep(300);
        assertEquals("no answer: not asked again at once", 1, asked.size());
        assertTrue(asked.get(0), asked.get(0).contains("latitude=48.86&longitude=2.29&"));
        assertFalse("the exact spot is nobody's business", asked.get(0).contains("48.858"));

        PlaceNews.WEATHER.forget();
        answer = "{\"current\":{\"temperature_2m\":-0.3,\"weather_code\":85,\"wind_speed_10m\":14.6}}";
        assertEquals("0°C Snow Showers\nWind: 15 km/h", wait(PlaceNews.WEATHER, here));
        int then = asked.size();
        for (int i = 0; i < 20; i++) PlaceNews.WEATHER.at(at(48.86, 2.30, 0));
        SystemClock.sleep(300);
        assertEquals("the next street has the same weather", then, asked.size());
        assertEquals("Thunderstorm", PlaceNews.sky(95));
        assertEquals("Fog", PlaceNews.sky(48));
    }

    /** FadCam's address stayed the same for a kilometre. */
    @Test public void theStreetWhereItIs() {
        answer = "{\"display_name\":\"5, Test Street, 75007, Paris, France\"}";
        Location here = at(48.8582, 2.2945, 0);
        assertEquals("5, Test Street, Paris, France", wait(PlaceNews.ADDRESS, here));
        assertEquals("a few steps on: the same", 1, asked.size());
        PlaceNews.ADDRESS.at(at(48.8583, 2.2945, 0));
        assertEquals("900 m away it is not that street", "", PlaceNews.ADDRESS.at(at(48.8663, 2.2945, 0)));
    }

    // ---- the whole stamp -----------------------------------------------------------------------------------

    @Test public void theWholeStamp() {
        set.sharedPreferences.edit().clear().commit();
        set.sharedPreferences.edit().putString(com.fadcam.Constants.PREF_WATERMARK_OPTION, "timestamp").commit();
        Stamp s = new Stamp(app);
        assertTrue("only the time: " + s.getWatermarkText(), s.getWatermarkText().matches("\\d\\d/\\w{3}/\\d{4} \\d\\d:\\d\\d:\\d\\d [AP]M"));
        assertEquals("", s.extras());
        assertTrue("nothing to wait for", s.ready());

        assertEquals("GMT+0", Stamp.zone(0));
        assertEquals("GMT+5:30", Stamp.zone(19_800_000));
        assertEquals("half an hour behind keeps its minus", "GMT-0:30", Stamp.zone(-1_800_000));
        assertEquals("GMT-3:30", Stamp.zone(-12_600_000));

        set.sharedPreferences.edit().putString(com.fadcam.Constants.PREF_WATERMARK_OPTION, "no_watermark").commit();
        assertEquals("", s.getWatermarkText());
        s.stop();
    }

    /** The gadget and the stamp hear with one microphone, and neither takes it from the other. */
    @Test public void theMicrophoneIsSharedAndLetGo() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        Object film = new Object(), meter = new Object();
        assertTrue(RoomSound.hold(app, film));
        assertTrue(RoomSound.hold(app, meter));
        for (int i = 0; i < 40 && RoomSound.db() < 0; i++) SystemClock.sleep(100);
        assertTrue("it hears: " + RoomSound.db(), RoomSound.db() >= 0 && RoomSound.db() <= 90);
        RoomSound.drop(meter);
        SystemClock.sleep(400);
        assertTrue("the meter closed, the film still hears", RoomSound.db() >= 0);
        RoomSound.drop(film);
        SystemClock.sleep(600);
        assertTrue("and then nobody listens", RoomSound.db() < 0);
        assertTrue("again at once", RoomSound.hold(app, film));
        RoomSound.drop(film);
        assertTrue(RoomSound.hold(app, film));
        for (int i = 0; i < 40 && RoomSound.db() < 0; i++) SystemClock.sleep(100);
        assertTrue("quick changes do no harm", RoomSound.db() >= 0);
        RoomSound.drop(film);
    }
}
