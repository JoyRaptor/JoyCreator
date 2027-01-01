package com.fadcam.ui.faditor.project;

import com.fadcam.ui.faditor.model.SpineTail;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * What a project says, apart from when it was saved (STU-opensaves). Studio saves when it is left, changed or not, and every save
 * took a new time; that time is part of what the folder's copy is judged by, so a project that was only looked at passed for
 * changed, and a real change made to it on another phone could not simply come in any more.
 *
 * <p>Left out besides the time: the black Studio lays by itself under what lasts longer than the last clip, as long as nobody did
 * anything to it. It follows from the rest of the project and is laid again at every opening where it is missing.
 */
final class SameAsSaved {
    private SameAsSaved() { }

    /** What of the black is nobody's doing: which one it is, and how long. */
    private static final String[] ITS_OWN = {"id", "sourceUri", "inPointMs", "outPointMs", "sourceDurationMs"};

    /**
     * The same for two texts of one project that differ in nothing a person did; {@code project} is left as it was.
     *
     * @param plainBlack that black as it is written when nobody did anything to it
     */
    static String print(Gson gson, JsonObject project, JsonObject plainBlack) throws IOException {
        JsonObject o = new JsonObject();
        for (java.util.Map.Entry<String, JsonElement> e : project.entrySet()) {
            if ("lastModified".equals(e.getKey())) continue;
            o.add(e.getKey(), "timeline".equals(e.getKey()) && e.getValue().isJsonObject() ? withoutBlack(gson, e.getValue().getAsJsonObject(), plainBlack) : e.getValue());
        }
        MessageDigest d = digest();
        try (Writer w = to(d)) {
            gson.toJson(o, w);   // not as one text: a full film is megabytes
        }
        return new BigInteger(1, d.digest()).toString(16);
    }

    /** The saved text but for its time, which stands before anything a person wrote but the name (and there a quote is escaped). */
    static String ofText(String json) {
        String key = "\"lastModified\": ";
        int from = json.indexOf(key), to = from < 0 ? 0 : from + key.length();
        while (from >= 0 && to < json.length() && Character.isDigit(json.charAt(to))) to++;
        MessageDigest d = digest();
        try (Writer w = to(d)) {
            w.write(json, 0, Math.max(0, from));
            w.write(json, to, json.length() - to);
        } catch (IOException never) {
            throw new IllegalStateException(never);
        }
        return new BigInteger(1, d.digest()).toString(16);
    }

    static boolean mayHaveBlack(String json) { return json.contains(SpineTail.AUTO_BLANK_NAME); }

    private static Writer to(MessageDigest d) { return new OutputStreamWriter(new DigestOutputStream(new Nowhere(), d), StandardCharsets.UTF_8); }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException never) {
            throw new IllegalStateException(never);
        }
    }

    private static final class Nowhere extends OutputStream {
        @Override public void write(int b) { }
        @Override public void write(byte[] b, int off, int len) { }
    }

    private static JsonObject withoutBlack(Gson gson, JsonObject timeline, JsonObject plainBlack) {
        JsonElement c = timeline.get("clips");
        if (c == null || !c.isJsonArray() || c.getAsJsonArray().size() == 0) return timeline;
        JsonArray clips = c.getAsJsonArray();
        JsonElement last = clips.get(clips.size() - 1);
        if (!last.isJsonObject() || !rest(gson, last.getAsJsonObject()).equals(rest(gson, plainBlack))) return timeline;
        JsonArray own = new JsonArray();
        for (int i = 0; i < clips.size() - 1; i++) own.add(clips.get(i));
        JsonObject o = new JsonObject();
        JsonElement id = last.getAsJsonObject().get("id");
        for (java.util.Map.Entry<String, JsonElement> e : timeline.entrySet()) {
            o.add(e.getKey(), "clips".equals(e.getKey()) ? own : "layers".equals(e.getKey()) ? without(e.getValue(), id) : e.getValue());
        }
        return o;
    }

    /** The tracks without the item that stands for this clip. */
    private static JsonElement without(JsonElement at, JsonElement clipId) {
        if (at.isJsonArray()) {
            JsonArray a = new JsonArray();
            for (JsonElement e : at.getAsJsonArray()) {
                if (!e.isJsonObject() || clipId == null || !clipId.equals(e.getAsJsonObject().get("payloadId"))) a.add(without(e, clipId));
            }
            return a;
        }
        if (!at.isJsonObject()) return at;
        JsonObject o = new JsonObject();
        for (java.util.Map.Entry<String, JsonElement> e : at.getAsJsonObject().entrySet()) o.add(e.getKey(), without(e.getValue(), clipId));
        return o;
    }

    private static String rest(Gson gson, JsonObject clip) {
        JsonObject o = new JsonObject();
        for (java.util.Map.Entry<String, JsonElement> e : clip.entrySet()) {
            if (!java.util.Arrays.asList(ITS_OWN).contains(e.getKey())) o.add(e.getKey(), e.getValue());
        }
        return gson.toJson(o);
    }
}
