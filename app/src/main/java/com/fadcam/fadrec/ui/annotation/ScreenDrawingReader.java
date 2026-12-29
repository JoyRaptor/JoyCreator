package com.fadcam.fadrec.ui.annotation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.os.Environment;
import android.util.JsonReader;
import android.util.JsonToken;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;
import com.fadcam.fadrec.ui.annotation.objects.PathObject;
import com.fadcam.fadrec.ui.annotation.objects.ShapeObject;
import com.fadcam.fadrec.ui.annotation.objects.TextObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.joybrush.android.library.ScreenDrawings;

/**
 * FLD-f step 1: screen drawings for JoyBrush, which opens copies of them. Reads {@code project.fadrec} and draws with the
 * floating recorder's own things ({@link PathObject}, {@link TextObject}, {@link ShapeObject}), so the copy is what the
 * screen showed. It only ever reads.
 *
 * <p>Read as it streams by, not whole: a long lesson's file is mostly undo history, which is skipped, and a file cut short
 * still gives what came before the cut. A thing that cannot be read is counted and left out.</p>
 */
public final class ScreenDrawingReader implements ScreenDrawings.Host {
    private static final String TAG = "ScreenDrawingReader";
    private static final String PROJECT_FILE = "project.fadrec";
    /** Boxes in boxes in a thing: a real one has three. */
    private static final int DEEPEST = 16;

    private ScreenDrawingReader() { }

    public static void install() { ScreenDrawings.install(new ScreenDrawingReader()); }

    // ---- the list

    /** Both places {@link ProjectFileManager} looks in (which makes the first when it is asked; looking here makes nothing). */
    @NonNull @Override public List<ScreenDrawings.Entry> list(@NonNull Context context) {
        File documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        List<ScreenDrawings.Entry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (File place : new File[]{new File(documents, "Joy Creator/Screen drawings"), new File(documents, "FadRec/Projects")}) {
            File[] folders = place.listFiles(File::isDirectory);
            if (folders == null) continue;
            for (File folder : folders) {
                File file = new File(folder, PROJECT_FILE);
                if (!file.isFile() || !seen.add(folder.getName())) continue;
                String name = nameIn(file);
                out.add(new ScreenDrawings.Entry(file, name != null ? name : folder.getName(), file.lastModified()));
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    /** The name the person gave it, from the top of the file; the pages are not read for it. */
    @Nullable private static String nameIn(File file) {
        try (JsonReader in = reader(new FileInputStream(file))) {
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (key.equals("metadata")) {
                    String name = ((JSONObject) value(in, 0)).optString("name", "");
                    return name.trim().isEmpty() ? null : name;
                }
                if (key.equals("pages")) return null;
                in.skipValue();
            }
        } catch (IOException | RuntimeException | JSONException e) {
            FLog.w(TAG, "no name in " + file.getParentFile(), e);
        }
        return null;
    }

    private static JsonReader reader(InputStream in) {
        return new JsonReader(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16));
    }

    // ---- one drawing

    /** What has been read so far. */
    private static final class Reading {
        String name;
        int current;
        int damaged;
        final List<ScreenDrawings.Page> pages = new ArrayList<>();
        /** For each page read, its number in the file (deleted ones are not read). */
        final List<Integer> numbers = new ArrayList<>();
    }

    @NonNull @Override public ScreenDrawings.Read read(@NonNull InputStream input) {
        Reading r = new Reading();
        boolean cutShort = false;
        boolean pagesSeen = false;
        try (JsonReader in = reader(input)) {
            in.beginObject();
            while (in.hasNext()) {
                switch (in.nextName()) {
                    case "metadata": {
                        Object about = value(in, 0);
                        if (about instanceof JSONObject) r.name = ((JSONObject) about).optString("name", null);
                        break;
                    }
                    case "currentPageIndex": r.current = whole(in, 0); break;
                    case "pages": pagesSeen = true; pages(in, r); break;
                    default: in.skipValue();
                }
            }
        } catch (IOException | RuntimeException | JSONException e) {
            // The file ends in the middle, or is not one: what was read before that is kept if there is any.
            FLog.w(TAG, "the drawing stops being readable", e);
            cutShort = true;
        }
        if (r.pages.isEmpty() && (cutShort || !pagesSeen)) throw new IllegalArgumentException("nothing in it can be read");
        int at = r.numbers.indexOf(r.current);
        return new ScreenDrawings.Read(r.name, r.pages, Math.max(0, at), r.damaged, cutShort);
    }

    private static void pages(JsonReader in, Reading r) throws IOException, JSONException {
        in.beginArray();
        for (int number = 0; in.hasNext(); number++) {
            PageSoFar p = new PageSoFar();
            try {
                page(in, r, p);
            } catch (IOException | RuntimeException | JSONException e) {
                keep(r, p, number);     // the part of the page before the damage
                throw e;
            }
            keep(r, p, number);
        }
        in.endArray();
    }

    private static final class PageSoFar {
        String name = "";
        boolean deleted, black, white;
        int activeLayer;
        final List<ScreenDrawings.Layer> layers = new ArrayList<>();
        /** For each layer kept, its number in the file. */
        final List<Integer> numbers = new ArrayList<>();
        final RectF reach = new RectF();
    }

    private static void keep(Reading r, PageSoFar p, int number) {
        if (p.deleted) return;
        r.numbers.add(number);
        int active = p.numbers.indexOf(p.activeLayer);
        r.pages.add(new ScreenDrawings.Page(p.name.trim().isEmpty() ? "Page " + (number + 1) : p.name,
                p.black ? Color.BLACK : p.white ? Color.WHITE : 0, p.layers,
                active >= 0 ? active : p.layers.size() - 1, p.reach.right, p.reach.bottom));
    }

    private static void page(JsonReader in, Reading r, PageSoFar p) throws IOException, JSONException {
        in.beginObject();
        while (in.hasNext()) {
            switch (in.nextName()) {
                case "name": p.name = words(in, ""); break;
                case "deleted": p.deleted = yes(in, false); break;
                case "blackboardMode": p.black = yes(in, false); break;
                case "whiteboardMode": p.white = yes(in, false); break;
                case "activeLayerIndex": p.activeLayer = whole(in, 0); break;
                case "layers":
                    in.beginArray();
                    for (int number = 0; in.hasNext(); number++) {
                        LayerSoFar l = new LayerSoFar();
                        try {
                            layer(in, r, p, l);
                        } catch (IOException | RuntimeException | JSONException e) {
                            keep(p, l, number);
                            throw e;
                        }
                        keep(p, l, number);
                    }
                    in.endArray();
                    break;
                default: in.skipValue();     // undoHistory and redoHistory: most of a long lesson's file
            }
        }
        in.endObject();
    }

    private static final class LayerSoFar {
        String name = "";
        boolean visible = true, locked, deleted;
        float opacity = 1f;
        final List<AnnotationObject> things = new ArrayList<>();
    }

    private static void keep(PageSoFar p, LayerSoFar l, int number) {
        if (l.deleted) return;
        p.numbers.add(number);
        // The strength exactly as AnnotationView puts a layer down: a whole number out of 255.
        float opacity = (int) (255 * Math.max(0f, Math.min(1f, l.opacity))) / 255f;
        p.layers.add(new ScreenDrawings.Layer(l.name.trim().isEmpty() ? "Layer " + (number + 1) : l.name, l.visible, l.locked,
                opacity, l.things.size(), canvas -> draw(canvas, l.things)));
    }

    /** As AnnotationView draws a layer: every thing in the order it was made, the eraser among them. */
    private static void draw(Canvas canvas, List<AnnotationObject> things) {
        Matrix still = new Matrix();
        for (AnnotationObject o : things) o.draw(canvas, still);
    }

    private static void layer(JsonReader in, Reading r, PageSoFar p, LayerSoFar l) throws IOException, JSONException {
        in.beginObject();
        while (in.hasNext()) {
            switch (in.nextName()) {
                case "name": l.name = words(in, ""); break;
                case "visible": l.visible = yes(in, true); break;
                case "locked": l.locked = yes(in, false); break;
                case "deleted": l.deleted = yes(in, false); break;
                case "opacity": l.opacity = part(in, 1f); break;
                case "objects":
                    in.beginArray();
                    while (in.hasNext()) {
                        Object json = value(in, 0);
                        AnnotationObject o = json instanceof JSONObject ? thing((JSONObject) json) : null;
                        if (o == null) { r.damaged++; continue; }
                        reach(p.reach, o);      // also of what was rubbed out or undone: it was drawn on that screen too
                        if (!o.isDeleted() && o.isVisible()) l.things.add(o);
                    }
                    in.endArray();
                    break;
                default: in.skipValue();
            }
        }
        in.endObject();
    }

    @Nullable private static AnnotationObject thing(JSONObject json) {
        try {
            AnnotationObject o;
            switch (json.getString("type")) {
                case "PATH": o = new PathObject(); break;
                case "TEXT": o = new TextObject(); break;
                case "SHAPE": o = new ShapeObject(); break;
                default: return null;
            }
            o.fromJSON(json);
            return o;
        } catch (JSONException | RuntimeException e) {
            FLog.w(TAG, "a thing in the drawing cannot be read", e);
            return null;
        }
    }

    /**
     * How far right and down the screen went, by what was drawn on it: a line's points are where the finger was (moving the
     * line later changes its place, not its points); of words and shapes only the middle is sure to have been on the screen.
     */
    private static void reach(RectF reach, AnnotationObject o) {
        float x = o.getX(), y = o.getY();
        if (o instanceof PathObject) {
            RectF b = new RectF();
            ((PathObject) o).getPath().computeBounds(b, true);
            x = b.right;
            y = b.bottom;
        } else if (o instanceof ShapeObject) {
            RectF b = o.getBounds();
            x = b.centerX();
            y = b.centerY();
        }
        if (x > reach.right && x < Float.MAX_VALUE) reach.right = x;
        if (y > reach.bottom && y < Float.MAX_VALUE) reach.bottom = y;
    }

    // ---- values; one of the wrong kind is skipped and the usual one stands in

    private static String words(JsonReader in, String usual) throws IOException {
        if (in.peek() == JsonToken.STRING || in.peek() == JsonToken.NUMBER) return in.nextString();
        in.skipValue();
        return usual;
    }

    private static boolean yes(JsonReader in, boolean usual) throws IOException {
        if (in.peek() == JsonToken.BOOLEAN) return in.nextBoolean();
        in.skipValue();
        return usual;
    }

    private static float part(JsonReader in, float usual) throws IOException {
        if (in.peek() == JsonToken.NUMBER) return (float) in.nextDouble();
        in.skipValue();
        return usual;
    }

    private static int whole(JsonReader in, int usual) throws IOException {
        return (int) part(in, usual);
    }

    /** The next value as org.json has it, for the things' own fromJSON. */
    private static Object value(JsonReader in, int depth) throws IOException, JSONException {
        if (depth > DEEPEST) throw new JSONException("too many boxes in boxes");
        switch (in.peek()) {
            case BEGIN_OBJECT: {
                JSONObject o = new JSONObject();
                in.beginObject();
                while (in.hasNext()) o.put(in.nextName(), value(in, depth + 1));
                in.endObject();
                return o;
            }
            case BEGIN_ARRAY: {
                JSONArray a = new JSONArray();
                in.beginArray();
                while (in.hasNext()) a.put(value(in, depth + 1));
                in.endArray();
                return a;
            }
            case BOOLEAN: return in.nextBoolean();
            case NULL: in.nextNull(); return JSONObject.NULL;
            case NUMBER: return in.nextDouble();      // a colour is a whole number under 2^31: exact in a double
            default: return in.nextString();
        }
    }
}
