package com.fadcam.joyfolder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * P084: the person's app settings (theme, recording quality, Studio tool order...) as a readable file in the Joy
 * Creator folder, {@code .joycreator/settings.json}, so a reinstall or a second phone on the same folder starts as
 * they left it.
 *
 * <p><b>Only the settings named in {@link #ALLOWED} are ever written.</b> Anything else in the app's settings
 * (passwords and their hashes, remote sessions, AI keys, cloud accounts, where the folder is, location, opened
 * files, playback positions, device names) is never copied, and a key added to the app later stays out until someone
 * adds it here on purpose. Bringing settings back only fills in settings the app does not have yet: it never
 * overwrites a choice made on this phone.</p>
 */
public final class SettingsFile {

    private SettingsFile() {}

    public static final String FILE = JoyFolder.HIDDEN + "/settings.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** The settings that travel with the folder. Choices the person made, nothing secret, nothing per-device. */
    public static final Set<String> ALLOWED = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            // look of the app
            "app_theme", "app_icon", "pref_avatar_eye_color", "pref_header_logo_style",
            "pref_home_clock_hour_format", "pref_home_elapsed_alignment", "pref_home_elapsed_display_mode",
            "pref_home_elapsed_size", "pref_home_elapsed_font", "pref_home_elapsed_show_flag",
            "pref_home_elapsed_background", "pref_home_storage_indicator_style", "pref_home_storage_show_total",
            "pref_home_time_left_color",
            // recording
            "video_frame_rate", "video_codec", "video_bitrate", "camera_selection", "pref_record_audio",
            "audio_bitrate", "audio_sampling_rate", "fadrec_live_viz", "fadrec_live_viz_style",
            "screen_recording_resolution", "screen_recording_fps", "screen_recording_bitrate",
            "screen_recording_orientation",
            "dual_camera_enabled", "dual_camera_pip_position", "dual_camera_pip_size", "dual_camera_primary",
            "dual_camera_show_border", "dual_camera_round_corners", "dual_camera_pip_margin_dp",
            "pref_motion_mode_enabled", "pref_motion_trigger_mode", "pref_motion_sensitivity",
            "pref_motion_analysis_fps", "pref_motion_debounce_ms", "pref_motion_post_roll_ms",
            "pref_motion_pre_roll_seconds", "pref_motion_auto_torch_enabled",
            // watermark
            "watermark_option", "watermark_custom_text", "watermark_update_interval", "watermark_location_format",
            "watermark_speed_enabled", "watermark_altitude_enabled", "watermark_compass_enabled",
            "watermark_noise_enabled", "watermark_weather_enabled", "watermark_timezone_enabled",
            "watermark_timezone_format", "watermark_utm_enabled", "watermark_accuracy_enabled",
            // playing and editing
            "pref_quick_speed", "pref_playback_muted", "studio_ripple_check_choice",
            "pref_faditor_tool_order", "pref_faditor_tool_pins", "pref_faditor_tool_order_mode")));

    /** The allowed settings of {@code all}, as the file's text. Values of other types than these are left out. */
    public static byte[] body(Map<String, ?> all) {
        JsonObject values = new JsonObject();
        for (Map.Entry<String, ?> e : new TreeMap<>(all).entrySet()) {
            if (!ALLOWED.contains(e.getKey())) continue;
            JsonObject v = typed(e.getValue());
            if (v != null) values.add(e.getKey(), v);
        }
        JsonObject o = new JsonObject();
        o.addProperty("joySettings", 1);
        o.add("settings", values);
        return GSON.toJson(o).getBytes(StandardCharsets.UTF_8);
    }

    private static JsonObject typed(Object v) {
        JsonObject o = new JsonObject();
        if (v instanceof Boolean) { o.addProperty("type", "boolean"); o.addProperty("value", (Boolean) v); }
        else if (v instanceof Integer) { o.addProperty("type", "int"); o.addProperty("value", (Integer) v); }
        else if (v instanceof Long) { o.addProperty("type", "long"); o.addProperty("value", (Long) v); }
        else if (v instanceof Float) { o.addProperty("type", "float"); o.addProperty("value", (Float) v); }
        else if (v instanceof String) { o.addProperty("type", "string"); o.addProperty("value", (String) v); }
        else return null;   // string sets and anything else: not carried
        return o;
    }

    /** Write the allowed settings into the folder, unless the file already says exactly that. */
    public static boolean write(JoyFolder jf, Map<String, ?> all) throws IOException {
        byte[] b = body(all);
        if (jf.fs.stat(FILE) != null && Arrays.equals(b, Versions.read(jf.fs, FILE))) return false;
        jf.writeAtomic(FILE, b);
        return true;
    }

    /**
     * The settings in the folder's file that the app does not have yet ({@code have}), typed, and only allowed
     * ones (a hand-edited file can't smuggle anything else in). Empty when there is no file or it can't be read.
     */
    public static Map<String, Object> missing(JoyFolder jf, Set<String> have) {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            if (jf.fs.stat(FILE) == null) return out;
            JsonElement el;
            try (InputStream in = jf.fs.open(FILE)) {
                el = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
            if (!el.isJsonObject() || !el.getAsJsonObject().has("settings")) return out;
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().getAsJsonObject("settings").entrySet()) {
                String k = e.getKey();
                if (!ALLOWED.contains(k) || have.contains(k) || !e.getValue().isJsonObject()) continue;
                JsonObject v = e.getValue().getAsJsonObject();
                if (!v.has("type") || !v.has("value")) continue;
                JsonElement val = v.get("value");
                switch (v.get("type").getAsString()) {
                    case "boolean": out.put(k, val.getAsBoolean()); break;
                    case "int": out.put(k, val.getAsInt()); break;
                    case "long": out.put(k, val.getAsLong()); break;
                    case "float": out.put(k, val.getAsFloat()); break;
                    case "string": out.put(k, val.getAsString()); break;
                    default: break;
                }
            }
        } catch (IOException | RuntimeException bad) {
            out.clear();
        }
        return out;
    }
}
