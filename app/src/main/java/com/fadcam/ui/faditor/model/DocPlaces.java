package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a document's headings stood when its Scroll was set. Scroll is a share of the page, so adding a paragraph to the
 * file (or making the text bigger) used to slide every key off the heading it was put on. With this, a place on the page
 * as it was finds the same place on the page as it is: headings match by their words, what lies between two of them keeps
 * its share of the way. Pure.
 */
public final class DocPlaces {

    private static final int MOST = 300;

    public final float width, height;
    private final String[] heads;
    private final float[] ys;

    private DocPlaces(float width, float height, String[] heads, float[] ys) {
        this.width = width;
        this.height = height;
        this.heads = heads;
        this.ys = ys;
    }

    @NonNull
    public static DocPlaces of(@NonNull DocLayout l) {
        int n = Math.min(MOST, l.headings.size());
        String[] h = new String[n];
        float[] y = new float[n];
        for (int i = 0; i < n; i++) {
            h[i] = l.headings.get(i).text;
            y[i] = l.headings.get(i).y;
        }
        return new DocPlaces(l.width, l.height, h, y);
    }

    /** True when {@code l} is the page this was taken from (nothing moved). */
    public boolean fits(@NonNull DocLayout l) {
        if (Math.abs(l.height - height) > 0.5f || Math.abs(l.width - width) > 0.5f || Math.min(MOST, l.headings.size()) != heads.length) return false;
        for (int i = 0; i < heads.length; i++) {
            if (Math.abs(ys[i] - l.headings.get(i).y) > 0.5f || !heads[i].equals(l.headings.get(i).text)) return false;
        }
        return true;
    }

    /** Where document y {@code y} of the page as it was is on {@code l}. */
    public float on(@NonNull DocLayout l, float y) {
        float y0 = 0f, to0 = 0f, y1 = height, to1 = l.height;
        int from = 0;
        for (int i = 0; i < heads.length; i++) {
            int at = -1;
            for (int k = from; k < l.headings.size(); k++) if (l.headings.get(k).text.equals(heads[i])) { at = k; break; }
            if (at < 0) continue;                                                       // renamed or gone: its neighbours carry it
            from = at + 1;
            float to = l.headings.get(at).y;
            if (ys[i] <= y + 0.01f) { y0 = ys[i]; to0 = to; }
            else { y1 = ys[i]; to1 = to; break; }
        }
        return y1 - y0 < 0.01f ? to0 : to0 + (y - y0) / (y1 - y0) * (to1 - to0);
    }

    @NonNull
    JsonObject toJson() {
        JsonObject j = new JsonObject();
        j.addProperty("w", width);
        j.addProperty("h", height);
        JsonArray a = new JsonArray();
        for (int i = 0; i < heads.length; i++) {
            a.add(heads[i]);
            a.add(ys[i]);
        }
        j.add("heads", a);
        return j;
    }

    @Nullable
    static DocPlaces fromJson(@Nullable JsonElement e) {
        if (e == null || !e.isJsonObject()) return null;
        JsonObject j = e.getAsJsonObject();
        JsonArray a = j.getAsJsonArray("heads");
        List<String> h = new ArrayList<>();
        List<Float> y = new ArrayList<>();
        for (int i = 0; i + 1 < a.size() && h.size() < MOST; i += 2) {
            h.add(a.get(i).getAsString());
            y.add(a.get(i + 1).getAsFloat());
        }
        float[] ys = new float[y.size()];
        for (int i = 0; i < ys.length; i++) ys[i] = y.get(i);
        return new DocPlaces(j.get("w").getAsFloat(), j.get("h").getAsFloat(), h.toArray(new String[0]), ys);
    }
}
