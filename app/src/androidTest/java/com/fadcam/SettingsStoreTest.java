package com.fadcam;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.AssetManager;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.dualcam.DualCameraConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Saved settings carry over exactly. Everything the settings store can be asked or told is tried on a store of the test's own (the
 * person's is never opened) and written down line by line; {@code settings_store.txt} is what the store of 24 December 2026 did, and
 * {@code old_settings.xml} the file it left. A store that takes its place reads that file and does the same.
 */
@RunWith(AndroidJUnit4.class)
public class SettingsStoreTest {

    private static final String MINE = "TEST_settings_store";
    /** Answers of the phone, not of the store. */
    private static final Set<String> PHONE = new HashSet<>(Arrays.asList("getMaxSupportedZoomRatio", "getMinSupportedZoomRatio"));
    /** Nothing in the app asked these any more; they went with the old store. */
    private static final Set<String> GONE = new HashSet<>(Arrays.asList(
            "clearNotificationHistory", "clearOpenedVideoUris", "getBatteryCapacityMah", "getBatteryWarningThreshold",
            "getExposureCompensationMax", "getExposureCompensationMin", "getExposureCompensationStep", "getMotionZonesJson",
            "getNotificationHistory", "getNotificationUnreadCount", "getSavedPlaybackPositionMs", "getSavedPlaybackPositionMsByFilename",
            "isOrientationLandscape", "isScreenRecordingElapsedTimeLabelsVisible", "isScreenRecordingWatermarkEnabled",
            "isVideoCodecExist", "resetAudioSettingsToDefault", "saveNotificationHistory", "setBatteryCapacityMah",
            "setBatteryWarningThreshold", "setMotionZonesJson", "setNotificationUnreadCount", "setScreenRecordingElapsedTimeLabelsVisible",
            "setScreenRecordingWatermarkEnabled"));

    private static final Object[] FULL = {Constants.PREF_APP_THEME, "Crimson Bloom", Constants.PREF_VIDEO_FRAME_RATE, 24,
            Constants.PREF_SCREEN_RECORDING_RESOLUTION, "1920x1080", "notification_preset", "custom",
            Constants.PREF_OPENED_VIDEO_URIS, new HashSet<>(Collections.singleton("zz"))};

    private Context app, own;
    private SharedPreferences p;
    private SharedPreferencesManager store;
    private final List<String> said = new ArrayList<>();

    @Before public void start() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        own = new ContextWrapper(app) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                assertEquals("the one file of settings", Constants.PREFS_NAME, name);
                return app.getSharedPreferences(MINE, mode);
            }

            @Override public Context getApplicationContext() { return this; }
        };
        p = app.getSharedPreferences(MINE, Context.MODE_PRIVATE);
        only();
    }

    @After public void end() {
        p.edit().clear().commit();
        app.deleteSharedPreferences(MINE);
        app.deleteSharedPreferences(MINE + "_old");
    }

    @Test public void everythingAsBefore() throws Exception {
        List<Method> asks = new ArrayList<>(), tells = new ArrayList<>();
        for (Method m : SharedPreferencesManager.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(m.getModifiers()) || m.isSynthetic() || m.getName().equals("getInstance") || PHONE.contains(m.getName())) continue;
            (m.getReturnType() == void.class ? tells : asks).add(m);
        }
        asks.sort((a, b) -> sign(a).compareTo(sign(b)));
        tells.sort((a, b) -> sign(a).compareTo(sign(b)));

        only();
        Map<String, String> plain = answers("new", asks, null);
        for (Object[] s : states()) {
            only(s);
            answers(name(s), asks, plain);
        }
        for (Method m : tells) for (Object[] with : tries(m)) for (boolean full : new boolean[]{false, true}) {
            only(full ? FULL : new Object[0]);
            Map<String, ?> was = all();
            String end = call(m, with);
            said.add("tell" + (full ? "+ " : " ") + sign(m) + " " + show(with) + " = " + end + changed(was, all()));
        }

        // The file a whole life with the store leaves, and what is read from it.
        only();
        for (Method m : tells) {
            if (m.getName().startsWith("clear") || m.getName().startsWith("reset")) continue;
            List<Object[]> t = tries(m);
            for (int i = t.size() - 1; i >= 0; i--) if (call(m, t.get(i)).equals("null")) break;     // the last thing it takes
        }
        p.edit().commit();
        File here = new File(app.getDataDir(), "shared_prefs/" + MINE + ".xml");
        write("old_settings.xml", bytes(new FileInputStream(here)));

        AssetManager kept = InstrumentationRegistry.getInstrumentation().getContext().getAssets();
        boolean known = Arrays.asList(Objects.requireNonNull(kept.list(""))).contains("settings_store.txt");
        if (known) {
            byte[] old = bytes(kept.open("old_settings.xml"));
            try (FileOutputStream o = new FileOutputStream(new File(here.getParentFile(), MINE + "_old.xml"))) { o.write(old); }
            Map<String, ?> was = app.getSharedPreferences(MINE + "_old", Context.MODE_PRIVATE).getAll();
            assertTrue("the old file is read: " + was.size(), was.size() > 80);
            only();
            for (Map.Entry<String, ?> e : was.entrySet()) put(e.getKey(), e.getValue());
        }
        answers("the old file", asks, null);
        write("settings_store.txt", (String.join("\n", said) + "\n").getBytes(StandardCharsets.UTF_8));

        assertTrue("there is no record of the old store to hold this one against", known);
        Set<String> now = new HashSet<>();
        for (Method m : asks) now.add(m.getName());
        for (Method m : tells) now.add(m.getName());
        for (String n : GONE) assertFalse(n + " is gone", now.contains(n));
        List<String> want = new ArrayList<>();
        for (String l : new String(bytes(kept.open("settings_store.txt")), StandardCharsets.UTF_8).split("\r?\n")) {
            if (l.startsWith("ask «app_icon ") || l.contains(" getAppIconResId(")) continue;     // the app has one icon since 1 January 2027
            if (!GONE.contains(l.replaceAll("^(ask «[^»]*»|tell\\+?) (\\w+)\\(.*$", "$2"))) want.add(l);
        }
        for (String l : said) {
            assertFalse("an icon of before changes an answer: " + l, l.startsWith("ask «app_icon "));
            if (l.contains(" getAppIconResId(")) assertTrue(l, l.endsWith("= ic_launcher"));
        }
        said.removeIf(l -> l.contains(" getAppIconResId("));
        List<String> wrong = new ArrayList<>();
        Set<String> a = new HashSet<>(want), b = new HashSet<>(said);
        for (String l : want) if (!b.contains(l)) wrong.add("- " + l);
        for (String l : said) if (!a.contains(l)) wrong.add("+ " + l);
        assertTrue(wrong.size() + " lines differ:\n" + String.join("\n", wrong.subList(0, Math.min(40, wrong.size()))), wrong.isEmpty());
        assertEquals(want.size(), said.size());
    }

    // ---- what is tried

    private static List<Object[]> states() {
        List<Object[]> all = new ArrayList<>();
        for (String t : new String[]{"AMOLED", "amoled", "Faded Night", "Joy Creator", "Crimson Bloom", "Premium Gold", "Silent Forest",
                "Shadow Alloy", "Pookie Pink", "Snow Veil", "zz"}) all.add(new Object[]{Constants.PREF_APP_THEME, t, "clock_card_color", "#123456"});
        for (String i : icons()) all.add(new Object[]{Constants.PREF_APP_ICON, i});
        for (String n : new String[]{"default", "system_update", "downloading", "syncing", "custom", "zz"}) {
            all.add(new Object[]{"notification_preset", n});
            all.add(new Object[]{"notification_preset", n, "custom_notification_title", "", "custom_notification_text", ""});
            all.add(new Object[]{"notification_preset", n, "custom_notification_title", "My title", "custom_notification_text", "My words"});
        }
        for (VideoCodec c : VideoCodec.values()) all.add(new Object[]{Constants.PREF_VIDEO_CODEC, c.name()});
        all.add(new Object[]{Constants.PREF_VIDEO_CODEC, "zz"});
        for (CameraType c : CameraType.values()) all.add(new Object[]{Constants.PREF_CAMERA_SELECTION, c.name()});
        for (String s : new String[]{"1280x720", "zz", "5", "10xab", "", "1x2x3"}) all.add(new Object[]{Constants.PREF_SCREEN_RECORDING_RESOLUTION, s});
        for (String s : new String[]{"people", "objects", "both", "zz"}) all.add(new Object[]{Constants.PREF_DF_CAPTURE_SCOPE, s});
        for (String s : new String[]{"city_country", "address", "zz"}) all.add(new Object[]{Constants.PREF_WATERMARK_LOCATION_FORMAT, s});
        for (int f : new int[]{-3, 0, 1, 40}) all.add(new Object[]{Constants.PREF_MOTION_ANALYSIS_FPS, f});
        all.add(new Object[]{Constants.PREF_CAMERA_SELECTION, "zz", Constants.PREF_DUAL_CAMERA_PIP_POSITION, "zz",
                Constants.PREF_DUAL_CAMERA_PIP_SIZE, "zz", Constants.PREF_DUAL_CAMERA_PRIMARY, "zz", "pref_streaming_mode", "zz"});
        all.add(new Object[]{Constants.PREF_DUAL_CAMERA_PIP_POSITION, "TOP_LEFT", Constants.PREF_DUAL_CAMERA_PIP_SIZE, "SMALL",
                Constants.PREF_DUAL_CAMERA_PRIMARY, "FRONT", Constants.PREF_DUAL_CAMERA_SHOW_BORDER, false,
                Constants.PREF_DUAL_CAMERA_ROUND_CORNERS, false, Constants.PREF_DUAL_CAMERA_PIP_MARGIN_DP, 3});
        all.add(new Object[]{Constants.PREF_VIDEO_FRAME_RATE, 24});
        all.add(new Object[]{Constants.PREF_VIDEO_FRAME_RATE, 24, Constants.PREF_VIDEO_FRAME_RATE_BACK, 60});
        all.add(new Object[]{Constants.PREF_VIDEO_FRAME_RATE_FRONT, 15, Constants.PREF_ZOOM_RATIO_FRONT, 2f, Constants.PREF_ZOOM_RATIO_BACK, 3f});
        all.add(new Object[]{Constants.PREF_SELECTED_BACK_CAMERA_ID, "77"});
        all.add(new Object[]{"bitrate_mode_custom", true});
        all.add(new Object[]{"bitrate_mode_custom", true, "bitrate_custom_value", 9000});
        all.add(new Object[]{Constants.PREF_VIDEO_RESOLUTION_WIDTH, 3840, Constants.PREF_VIDEO_RESOLUTION_HEIGHT, 2160});
        all.add(new Object[]{"screen_film_fill", false});
        all.add(new Object[]{"applock_session_unlocked", true});
        all.add(new Object[]{"video_split_size_mb", 0});
        all.add(new Object[]{"video_split_size_mb", -4});
        all.add(new Object[]{Constants.PREF_FAILED_PHYSICAL_CAMERA_IDS, new HashSet<>(Arrays.asList("3", "4")),
                Constants.PREF_OPENED_VIDEO_URIS, new HashSet<>(Arrays.asList("a", "b"))});
        all.add(new Object[]{"video_pos_zz", 700L, "video_pos_fn_people", 900L, "video_pos_people", -2L});
        // Of another kind than it should be: whatever happens, happens the same.
        all.add(new Object[]{Constants.PREF_RECORD_AUDIO, "yes", Constants.PREF_AUDIO_BITRATE, "loud", Constants.PREF_WATERMARK_OPTION, 4});
        return all;
    }

    /** The icons the app could once stand under, and one that never was. */
    private static List<String> icons() {
        return Arrays.asList("alternative", "bat", "black", "calculator", "car", "clock", "default", "faded", "football", "jet", "minimal",
                "noor", "notes", "pakistan", "redbinary", "weather", "zz");
    }

    private List<Object[]> tries(Method m) {
        List<Object[]> all = new ArrayList<>();
        all.add(new Object[0]);
        for (Class<?> t : m.getParameterTypes()) {
            List<Object[]> next = new ArrayList<>();
            for (Object[] so : all) for (Object v : values(m, t)) {
                Object[] with = Arrays.copyOf(so, so.length + 1);
                with[so.length] = v;
                next.add(with);
            }
            all = next;
        }
        return all;
    }

    private Object[] values(Method m, Class<?> t) {
        if (t == Context.class) return new Object[]{own};
        if (t == boolean.class) return new Object[]{false, true};
        if (t == int.class) return m.getParameterTypes().length > 1 ? new Object[]{-5, 1280} : new Object[]{-5, 0, 1, 7, 101, 20000};
        if (t == long.class) return new Object[]{-1L, 0L, 700L, 5_000_000_000L};
        if (t == float.class) return new Object[]{-1f, 0.5f, 2f};
        if (t == Set.class) return new Object[]{null, new HashSet<>(), new HashSet<>(Arrays.asList("a", "b"))};
        if (t == String.class) return m.getName().contains("IconResId") ? icons().toArray() : new Object[]{null, "", "zz", "people", "landscape"};
        if (t == DualCameraConfig.class) return new Object[]{null, new DualCameraConfig.Builder().build(), new DualCameraConfig.Builder()
                .pipPosition(DualCameraConfig.PipPosition.TOP_LEFT).pipSize(DualCameraConfig.PipSize.SMALL)
                .primaryCamera(DualCameraConfig.PrimaryCamera.FRONT).showPipBorder(false).roundPipCorners(false).pipMarginDp(3).build()};
        if (t.isEnum()) {
            List<Object> all = new ArrayList<>(Arrays.asList(t.getEnumConstants()));
            all.add(0, null);
            return all.toArray();
        }
        throw new AssertionError("nothing to try for " + t + " of " + m);
    }

    // ---- how it is written down

    private Map<String, String> answers(String state, List<Method> asks, Map<String, String> plain) throws Exception {
        Map<String, String> all = new TreeMap<>();
        Map<String, ?> kept = all();
        for (Method m : asks) for (Object[] with : tries(m)) {
            if (!all().equals(kept)) {       // the last one asked wrote something
                only();
                for (Map.Entry<String, ?> e : kept.entrySet()) put(e.getKey(), e.getValue());
            }
            store = fresh();
            String q = sign(m) + " " + show(with), a = call(m, with) + changed(kept, all());
            all.put(q, a);
            if (plain == null || !a.equals(plain.get(q))) said.add("ask «" + state + "» " + q + " = " + a);
        }
        return all;
    }

    private String call(Method m, Object[] with) {
        try {
            Object r = m.invoke(store, with);
            return m.getName().endsWith("IconResId") ? own.getResources().getResourceEntryName((Integer) r) : show(r);
        } catch (InvocationTargetException e) {
            return "! " + e.getCause().getClass().getSimpleName();
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private static String sign(Method m) {
        StringBuilder b = new StringBuilder();
        for (Class<?> t : m.getParameterTypes()) b.append(b.length() > 0 ? " " : "").append(t.getSimpleName());
        return m.getName() + "(" + b + ")";
    }

    private static String changed(Map<String, ?> was, Map<String, ?> now) {
        StringBuilder b = new StringBuilder();
        Set<String> keys = new TreeSet<>();
        for (String k : was.keySet()) keys.add(k);
        for (String k : now.keySet()) keys.add(String.valueOf(k));
        for (String k : keys) {
            Object v = now.get(k);
            if (v == null) b.append(" | ").append(k).append(" away");
            else if (!v.equals(was.get(k))) {
                b.append(" | ").append(k).append(" := ").append(v instanceof Set ? "Set" : v.getClass().getSimpleName()).append(' ').append(show(v));
            }
        }
        return b.toString();
    }

    private static String show(Object o) {
        if (o instanceof Object[]) {
            StringBuilder b = new StringBuilder();
            for (Object x : (Object[]) o) b.append('<').append(show(x)).append('>');
            return b.toString();
        }
        if (o instanceof Context) return "context";
        if (o instanceof Set) return new TreeSet<>((Set<?>) o).toString();
        if (o instanceof DualCameraConfig) {
            DualCameraConfig c = (DualCameraConfig) o;
            return c.getPipPosition() + " " + c.getPipSize() + " " + c.getPrimaryCamera() + " " + c.isShowPipBorder() + " " + c.isRoundPipCorners()
                    + " " + c.getPipMarginDp();
        }
        return String.valueOf(o).replace("\n", "\\n");
    }

    private static String name(Object[] s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length; i += 2) b.append(i > 0 ? ", " : "").append(s[i]).append(' ').append(show(s[i + 1]));
        return b.toString();
    }

    private SharedPreferencesManager fresh() throws Exception {
        Constructor<SharedPreferencesManager> c = SharedPreferencesManager.class.getDeclaredConstructor(Context.class);
        c.setAccessible(true);
        return c.newInstance(own);
    }

    /** The store holds this and nothing else, and has just been opened. */
    private void only(Object... s) throws Exception {
        p.edit().clear().commit();
        put(s);
        store = fresh();
    }

    @SuppressWarnings("unchecked") private void put(@NonNull Object... s) {
        SharedPreferences.Editor e = p.edit();
        for (int i = 0; i < s.length; i += 2) {
            String k = (String) s[i];
            Object v = s[i + 1];
            if (v instanceof String) e.putString(k, (String) v);
            else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) e.putInt(k, (Integer) v);
            else if (v instanceof Long) e.putLong(k, (Long) v);
            else if (v instanceof Float) e.putFloat(k, (Float) v);
            else e.putStringSet(k, (Set<String>) v);
        }
        e.commit();
    }

    private Map<String, Object> all() {
        Map<String, Object> a = new TreeMap<>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) a.put(String.valueOf(e.getKey()), e.getValue());     // a key may be null
        return a;
    }

    private void write(String name, byte[] all) throws IOException {
        File d = new File(app.getFilesDir(), "avatar-emu/settings");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name))) { o.write(all); }
    }

    private static byte[] bytes(InputStream from) throws IOException {
        try (InputStream in = from; ByteArrayOutputStream o = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }
}
