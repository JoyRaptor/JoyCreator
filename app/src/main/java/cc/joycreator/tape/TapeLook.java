package cc.joycreator.tape;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Locale;

/**
 * The tape's settings as text, as a project keeps them and as they are copied from one project into another.
 *
 * <pre>{"tapeLook": 1, "splitsHz": [110, 950, 6300], "presence": true, "bands": {"bass": {"color": "#FF4D42", "place": "below",
 * "shown": true}, "voice": ..., "presence": ..., "highs": ...}, "smooth": 0.2, "contrast": 1.15, ...}</pre>
 *
 * Something left out is as the app ships it; something that is there and wrong makes the whole text no good. When the sounds are read
 * ({@code analyzeEager}) is how the app works, not how a tape looks, and is not in it.
 */
public final class TapeLook {
    private static final String[] BANDS = {"bass", "voice", "presence", "highs"};
    private static final int HZ_LEAST = 20, HZ_MOST = 20_000;

    private TapeLook() {}

    @NonNull
    public static String text(@NonNull TapeWaveformStyle s) {
        JsonObject o = new JsonObject();
        o.addProperty("tapeLook", 1);
        JsonArray hz = new JsonArray();
        hz.add(s.lowHz);
        hz.add(s.presHz);
        hz.add(s.highHz);
        o.add("splitsHz", hz);
        o.addProperty("presence", s.presenceOn);
        JsonObject bands = new JsonObject();
        for (int b = 0; b < BANDS.length; b++) {
            JsonObject one = new JsonObject();
            one.addProperty("color", String.format(Locale.US, "#%06X", s.bandColor[b] & 0xFFFFFF));
            one.addProperty("place", s.bandLane[b] <= 0 ? "above" : "below");
            one.addProperty("shown", s.bandOn[b]);
            bands.add(BANDS[b], one);
        }
        o.add("bands", bands);
        o.addProperty("smooth", s.smooth);
        o.addProperty("contrast", s.contrast);
        o.addProperty("eachBandFull", s.perBandNormalize);
        o.addProperty("glow", s.fxGlow);
        o.addProperty("rounded", s.fxRound);
        o.addProperty("sparks", s.fxSparks);
        o.addProperty("tint", s.fxTint);
        o.addProperty("followVolume", s.followVolume);
        return new GsonBuilder().setPrettyPrinting().create().toJson(o);
    }

    /** Puts what {@code text} says into {@code to}. False, and {@code to} is as it was, when it is not a tape's settings. */
    public static boolean read(@Nullable String text, @NonNull TapeWaveformStyle to) {
        TapeWaveformStyle s = new TapeWaveformStyle();
        try {
            JsonElement all = JsonParser.parseString(text == null ? "" : text);
            JsonObject o = all.getAsJsonObject();
            if (number(o, "tapeLook", 0) < 1) return false;
            if (o.has("splitsHz")) {
                JsonArray hz = o.getAsJsonArray("splitsHz");
                if (hz.size() != 3) return false;
                int[] v = new int[3];
                for (int i = 0; i < 3; i++) v[i] = (int) Math.round(number(hz.get(i)));
                if (v[0] < HZ_LEAST || v[1] <= v[0] || v[2] <= v[1] || v[2] > HZ_MOST) return false;
                s.lowHz = v[0];
                s.presHz = v[1];
                s.highHz = v[2];
            }
            s.presenceOn = yes(o, "presence", s.presenceOn);
            if (o.has("bands")) {
                JsonObject bands = o.getAsJsonObject("bands");
                for (int b = 0; b < BANDS.length; b++) {
                    if (!bands.has(BANDS[b])) continue;
                    JsonObject one = bands.getAsJsonObject(BANDS[b]);
                    if (one.has("color")) {
                        String c = one.get("color").getAsString();
                        if (!c.matches("#[0-9a-fA-F]{6}")) return false;
                        s.bandColor[b] = 0xFF000000 | Integer.parseInt(c.substring(1), 16);
                    }
                    if (one.has("place")) {
                        String p = one.get("place").getAsString();
                        if (!p.equals("above") && !p.equals("below")) return false;
                        s.bandLane[b] = p.equals("above") ? -1 : 1;
                    }
                    s.bandOn[b] = yes(one, "shown", s.bandOn[b]);
                }
            }
            double smooth = number(o, "smooth", s.smooth), contrast = number(o, "contrast", s.contrast);
            if (smooth < 0 || smooth > 1 || contrast < 0.1 || contrast > 5) return false;
            s.smooth = (float) smooth;
            s.contrast = (float) contrast;
            s.perBandNormalize = yes(o, "eachBandFull", s.perBandNormalize);
            s.fxGlow = yes(o, "glow", s.fxGlow);
            s.fxRound = yes(o, "rounded", s.fxRound);
            s.fxSparks = yes(o, "sparks", s.fxSparks);
            s.fxTint = yes(o, "tint", s.fxTint);
            s.followVolume = yes(o, "followVolume", s.followVolume);
        } catch (RuntimeException notThese) {   // no JSON, or a word where a number belongs
            return false;
        }
        s.analyzeEager = to.analyzeEager;
        copy(s, to);
        return true;
    }

    /** Whether the sounds have to be read again to go from one to the other: they are kept split into bands. */
    public static boolean splitsDiffer(@NonNull TapeWaveformStyle a, @NonNull TapeWaveformStyle b) {
        return a.lowHz != b.lowHz || a.presHz != b.presHz || a.highHz != b.highHz || a.presenceOn != b.presenceOn;
    }

    public static void copy(@NonNull TapeWaveformStyle from, @NonNull TapeWaveformStyle to) {
        to.lowHz = from.lowHz;
        to.presHz = from.presHz;
        to.highHz = from.highHz;
        to.presenceOn = from.presenceOn;
        System.arraycopy(from.bandColor, 0, to.bandColor, 0, BANDS.length);
        System.arraycopy(from.bandLane, 0, to.bandLane, 0, BANDS.length);
        System.arraycopy(from.bandOn, 0, to.bandOn, 0, BANDS.length);
        to.smooth = from.smooth;
        to.contrast = from.contrast;
        to.perBandNormalize = from.perBandNormalize;
        to.fxGlow = from.fxGlow;
        to.fxRound = from.fxRound;
        to.fxSparks = from.fxSparks;
        to.fxTint = from.fxTint;
        to.followVolume = from.followVolume;
        to.analyzeEager = from.analyzeEager;
    }

    private static double number(JsonObject o, String name, double otherwise) { return o.has(name) ? number(o.get(name)) : otherwise; }

    private static double number(JsonElement e) {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("not a number: " + e);
        double v = e.getAsDouble();
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("not a number: " + e);
        return v;
    }

    private static boolean yes(JsonObject o, String name, boolean otherwise) {
        if (!o.has(name)) return otherwise;
        JsonElement e = o.get(name);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("not yes or no: " + e);
        return e.getAsBoolean();
    }
}
