package com.fadcam.vislab.studio;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.vislab.room.VisLabSession;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A film's MusicScape looks go with its project copy, as they were when it was asked for (edge hunt 12-24). The export's
 * process knew only their names and read the looks itself, once in its life: a look changed and filmed again came out as it
 * was in the first film, and one changed while the export got ready could go either way. They are the copy's first word,
 * which the project's own reader passes over.
 */
public final class LooksCarried {
    private static final String TAG = "LooksCarried";
    private static final String KEY = "visLooks";

    private LooksCarried() {}

    /** {@code projectJson} with every look its timeline draws, as this process has them now. Any thread. */
    @NonNull
    public static String into(@NonNull Context c, @NonNull Timeline t, @NonNull String projectJson) {
        VisLabSession s = VisLabSession.get(c);
        Map<String, String> looks = new LinkedHashMap<>();
        for (WaveformOverlayInstance o : LayerPreviewController.visibleWaveformOverlays(t)) {
            if (o.usesVisLab()) for (String id : o.getVisKeys().lookIds(o.getVisLook())) looks.put(id, null);
        }
        for (TextOverlayItem x : t.getTextOverlays()) {
            if (x.getDocObject() != null && x.getDocObject().visLook != null) looks.put(x.getDocObject().visLook, null);
        }
        // Before the folder is read this process knows no more than the other one will: that one waits for its own reading.
        if (looks.isEmpty() || !s.isLoaded()) return projectJson;
        for (Map.Entry<String, String> e : looks.entrySet()) e.setValue(s.lookJson(e.getKey()));
        return with(looks, projectJson);
    }

    /** {@code projectJson} with these looks (id to JSON, null for one that is gone). */
    @NonNull
    public static String with(@NonNull Map<String, String> looks, @NonNull String projectJson) {
        JsonObject o = new JsonObject();
        for (Map.Entry<String, String> e : looks.entrySet()) {
            o.add(e.getKey(), e.getValue() == null ? JsonNull.INSTANCE : JsonParser.parseString(e.getValue()));
        }
        return "{\"" + KEY + "\":" + o + "," + projectJson.substring(projectJson.indexOf('{') + 1);
    }

    /** The looks a project copy brought; empty when it brought none. */
    @NonNull
    public static Map<String, String> from(@NonNull String snapshot) {
        Map<String, String> out = new HashMap<>();
        try (JsonReader r = new JsonReader(new StringReader(snapshot))) {
            r.beginObject();
            if (!r.hasNext() || !KEY.equals(r.nextName())) return out;
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) {
                out.put(e.getKey(), e.getValue().isJsonNull() ? null : e.getValue().toString());
            }
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "the looks in the project copy could not be read", e);
        }
        return out;
    }

    /** The colour a look stands on in its room; black when it has none. */
    public static int backdrop(@Nullable String lookJson) {
        try {
            JsonObject o = lookJson == null ? null : JsonParser.parseString(lookJson).getAsJsonObject();
            if (o != null && o.has("background") && o.get("background").isJsonPrimitive()) return android.graphics.Color.parseColor(o.get("background").getAsString());
        } catch (RuntimeException e) {
            FLog.w(TAG, "the look's backdrop could not be read", e);
        }
        return android.graphics.Color.BLACK;
    }

    /** A look in the brand's five colours, as MusicScape shows it while those are on; as it is with none. */
    @NonNull
    public static String inBrand(@NonNull String lookJson, @Nullable String[] brand) {
        if (brand == null) return lookJson;
        JsonObject o = JsonParser.parseString(lookJson).getAsJsonObject();
        JsonArray pal = new JsonArray();
        for (String hex : brand) pal.add(hex);
        o.add("palette", pal);
        // A layer's own colours give way as well, as in the room (VisRenderer.useLayer).
        if (o.has("layers") && o.get("layers").isJsonArray()) {
            for (JsonElement l : o.getAsJsonArray("layers")) if (l.isJsonObject()) l.getAsJsonObject().remove("palette");
        }
        return o.toString();
    }

    /** The last looks {@link #worn} dressed: {the look, the colours, the look in them}. */
    private static final String[][] DRESSED = new String[8][];
    private static int next;

    /** A look as visualizer {@code o} wears it: in the brand colours it was brought in with, if any. Asked for every frame. */
    @Nullable
    public static String worn(@NonNull WaveformOverlayInstance o, @Nullable String lookJson) {
        String brand = o.getVisBrand();
        if (brand == null || lookJson == null) return lookJson;
        synchronized (DRESSED) {
            for (String[] d : DRESSED) if (d != null && d[1].equals(brand) && d[0].equals(lookJson)) return d[2];
            String[] five = brand.split(",");
            String in = five.length == 5 ? inBrand(lookJson, five) : lookJson;
            DRESSED[next++ % DRESSED.length] = new String[]{lookJson, brand, in};
            return in;
        }
    }
}
