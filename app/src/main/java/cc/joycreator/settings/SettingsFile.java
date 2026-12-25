package cc.joycreator.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.shortcuts.AppIcon;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The choices made in the app, as one file: written, read back, and put back. What belongs to this phone alone (the lock, the
 * remote's code, where films are kept, a take that runs) is never written and never touched, so a file can be handed to somebody.
 */
public final class SettingsFile {

    private static final String MARK = "joy_creator_settings", MADE = "made", SETS = "sets", TYPE = "t", VALUE = "v";
    private static final int MOST = 4 << 20;

    /** The stores that hold choices, by the room they are for. The app's own comes first. */
    private static final Map<String, Room> STORES = new LinkedHashMap<>();
    static {
        STORES.put(Constants.PREFS_NAME, Room.APP);
        STORES.put("capture_prompter", Room.CAPTURE);
        STORES.put("capture_gadgets", Room.CAPTURE);
        STORES.put("voice_recorder", Room.CAPTURE);
        STORES.put("fadrec_ui", Room.HOVER);
        STORES.put("floating_webcam_prefs", Room.HOVER);
        STORES.put("library_prefs", Room.STUDIO);
        STORES.put("studio_drawer", Room.STUDIO);
        STORES.put("studio_pick", Room.STUDIO);
        STORES.put("studio_marks", Room.STUDIO);
        STORES.put("studio_sound", Room.STUDIO);
        STORES.put("joybot_voice", Room.JOYBOT);
        STORES.put("joybot_language", Room.JOYBOT);
        STORES.put("widget_clock_prefs", Room.HOME);
    }

    /** Whose settings they are, as the person is told. */
    public enum Room { APP, CAPTURE, HOVER, STUDIO, JOYBOT, HOME }

    private static final Set<String> PHONES_OWN = new HashSet<>(Arrays.asList(
            Constants.COMPLETED_ONBOARDING_KEY, Constants.FIRST_INSTALL_CHECKED_KEY,
            Constants.PREF_IS_RECORDING_IN_PROGRESS, Constants.PREF_IS_SCREEN_RECORDING_IN_PROGRESS, Constants.PREF_RECORDING_START_TIME, Constants.PREF_RECORDING_PAUSE_STARTED_AT,
            Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, Constants.PREF_OPENED_VIDEO_URIS,
            SharedPreferencesManager.PREF_STORAGE_MODE, SharedPreferencesManager.PREF_CUSTOM_STORAGE_URI,
            SharedPreferencesManager.PREF_BATTERY_MAH, "fadex_notification_history"));
    private static final String[] PHONES_OWN_KINDS = {"applock", "remote_", "update_last_", "video_pos_"};

    /** Every store's choices, by store and name. */
    private final Map<String, Map<String, Object>> sets = new LinkedHashMap<>();
    /** When it was written; 0 when it does not say. */
    public final long made;

    private SettingsFile(long made) {
        this.made = made;
    }

    static boolean phonesOwn(@NonNull String name, @Nullable Object value) {
        if (PHONES_OWN.contains(name)) return true;
        for (String kind : PHONES_OWN_KINDS) if (name.startsWith(kind)) return true;
        if (value instanceof Set) {
            for (Object o : (Set<?>) value) if (place(o)) return true;
            return false;
        }
        return place(value);
    }

    /** A place on this phone means nothing on another one. */
    private static boolean place(@Nullable Object o) {
        if (!(o instanceof String)) return false;
        String s = (String) o;
        return s.startsWith("content://") || s.startsWith("file:/") || s.startsWith("/storage/") || s.startsWith("/data/");
    }

    // ── from the app, and from a file ─────────────────────────────────────────

    @NonNull public static SettingsFile now(@NonNull Context c) {
        SettingsFile f = new SettingsFile(System.currentTimeMillis());
        for (String store : STORES.keySet()) {
            Map<String, Object> all = new LinkedHashMap<>();
            for (Map.Entry<String, ?> e : prefs(c, store).getAll().entrySet()) {
                if (e.getValue() != null && !phonesOwn(e.getKey(), e.getValue())) all.put(e.getKey(), e.getValue());
            }
            f.sets.put(store, all);
        }
        return f;
    }

    /** As the app comes: nothing chosen yet. */
    @NonNull public static SettingsFile fresh() {
        SettingsFile f = new SettingsFile(0);
        for (String store : STORES.keySet()) f.sets.put(store, new LinkedHashMap<>());
        return f;
    }

    /** Null when it is no settings file. Reads the older kinds too: every name with its type, or bare values. */
    @Nullable public static SettingsFile read(@NonNull Context c, @NonNull InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] part = new byte[1 << 14];
        for (int n; (n = in.read(part)) > 0; ) {
            all.write(part, 0, n);
            if (all.size() > MOST) return null;
        }
        try {
            JSONObject root = new JSONObject(new String(all.toByteArray(), StandardCharsets.UTF_8));
            SettingsFile f = new SettingsFile(root.optLong(MADE));
            if (root.has(MARK)) {
                JSONObject sets = root.getJSONObject(SETS);
                for (String store : STORES.keySet()) if (sets.has(store)) f.sets.put(store, values(c, store, sets.getJSONObject(store)));
                return f.sets.isEmpty() ? null : f;
            }
            if (!root.has(Constants.COMPLETED_ONBOARDING_KEY)) return null;        // in every older file; some other app's file has not got it
            f.sets.put(Constants.PREFS_NAME, values(c, Constants.PREFS_NAME, root));
            return f;
        } catch (JSONException e) {
            return null;
        }
    }

    private static Map<String, Object> values(Context c, String store, JSONObject from) throws JSONException {
        Map<String, ?> now = prefs(c, store).getAll();
        Map<String, Object> out = new LinkedHashMap<>();
        for (Iterator<String> it = from.keys(); it.hasNext(); ) {
            String name = it.next();
            Object raw = from.get(name), v;
            if (raw instanceof JSONObject) v = typed((JSONObject) raw);
            else v = bare(raw, now.get(name));
            if (v != null && !phonesOwn(name, v)) out.put(name, v);
        }
        return out;
    }

    @Nullable private static Object typed(JSONObject o) throws JSONException {
        switch (o.optString(TYPE)) {
            case "bool": return o.getBoolean(VALUE);
            case "int": return o.getInt(VALUE);
            case "long": return o.getLong(VALUE);
            case "float": return (float) o.getDouble(VALUE);
            case "string": return o.getString(VALUE);
            case "string_set": return set(o.getJSONArray(VALUE));
            default: return null;
        }
    }

    /** The oldest files say a number without its kind: it is read as what this phone keeps there, and left out when it keeps nothing. */
    @Nullable private static Object bare(Object raw, @Nullable Object now) {
        if (raw instanceof Boolean || raw instanceof String) return now == null || now.getClass() == raw.getClass() ? raw : null;
        if (raw instanceof JSONArray) return set((JSONArray) raw);
        if (!(raw instanceof Number)) return null;
        Number n = (Number) raw;
        if (now instanceof Integer) return n.intValue();
        if (now instanceof Long) return n.longValue();
        if (now instanceof Float) return n.floatValue();
        return null;
    }

    private static Set<String> set(JSONArray a) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    @NonNull public byte[] bytes() {
        try {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, Map<String, Object>> s : sets.entrySet()) {
                JSONObject one = new JSONObject();
                for (Map.Entry<String, Object> e : s.getValue().entrySet()) {
                    Object v = e.getValue();
                    String type = v instanceof Boolean ? "bool" : v instanceof Integer ? "int" : v instanceof Long ? "long"
                            : v instanceof Float ? "float" : v instanceof Set ? "string_set" : "string";
                    one.put(e.getKey(), new JSONObject().put(TYPE, type).put(VALUE, v instanceof Set ? new JSONArray((Set<?>) v)
                            : v instanceof Float ? Double.valueOf(v.toString()) : v));
                }
                all.put(s.getKey(), one);
            }
            return new JSONObject().put(MARK, 1).put(MADE, made).put(SETS, all).toString(1).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IllegalStateException(e);      // only a number that is none
        }
    }

    // ── what it would change, and changing it ─────────────────────────────────

    /** How many choices would be different, by room; empty when all is already so. */
    @NonNull public Map<Room, Integer> changes(@NonNull Context c) {
        SettingsFile now = now(c);
        Map<Room, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> s : sets.entrySet()) {
            Map<String, Object> to = s.getValue(), from = Objects.requireNonNull(now.sets.get(s.getKey()));
            Set<String> names = new HashSet<>(to.keySet());
            names.addAll(from.keySet());
            int n = 0;
            for (String name : names) if (!Objects.equals(to.get(name), from.get(name))) n++;
            if (n > 0) out.merge(STORES.get(s.getKey()), n, Integer::sum);
        }
        return out;
    }

    /** Puts them in place of what is chosen now, which is kept first ({@link #before}). */
    public void use(@NonNull Context c) throws IOException {
        byte[] now = now(c).bytes();
        File kept = keep(c), part = new File(kept.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(now);
            out.getFD().sync();
        }
        if (!part.renameTo(kept)) throw new IOException("the settings of now could not be kept");
        AppIcon icon = AppIcon.now(c);
        for (Map.Entry<String, Map<String, Object>> s : sets.entrySet()) {
            SharedPreferences p = prefs(c, s.getKey());
            SharedPreferences.Editor to = p.edit();
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) if (!phonesOwn(e.getKey(), e.getValue())) to.remove(e.getKey());
            for (Map.Entry<String, Object> e : s.getValue().entrySet()) put(to, e.getKey(), e.getValue());
            to.commit();
        }
        AppIcon then = AppIcon.now(c);
        if (then != icon) then.use(c);      // the name alone would leave the old one on the home screen
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor to, String name, Object v) {
        if (v instanceof Boolean) to.putBoolean(name, (Boolean) v);
        else if (v instanceof Integer) to.putInt(name, (Integer) v);
        else if (v instanceof Long) to.putLong(name, (Long) v);
        else if (v instanceof Float) to.putFloat(name, (Float) v);
        else if (v instanceof Set) to.putStringSet(name, (Set<String>) v);
        else to.putString(name, (String) v);
    }

    /** The choices as they were before the last change here; null when there was none. */
    @Nullable public static SettingsFile before(@NonNull Context c) {
        File kept = keep(c);
        if (!kept.exists()) return null;
        try (InputStream in = new FileInputStream(kept)) {
            return read(c, in);
        } catch (IOException e) {
            return null;
        }
    }

    private static File keep(Context c) {
        return new File(c.getFilesDir(), "settings-before.json");
    }

    private static SharedPreferences prefs(Context c, String store) {
        return c.getApplicationContext().getSharedPreferences(store, Context.MODE_PRIVATE);
    }
}
