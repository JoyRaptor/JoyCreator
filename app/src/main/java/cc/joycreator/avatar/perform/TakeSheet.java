package cc.joycreator.avatar.perform;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import androidx.annotation.Nullable;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.SheetName;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.CharacterPictures;
import cc.joycreator.avatar.studio.CharacterPoser;
import cc.joycreator.avatar.studio.CharacterPosers;
import cc.joycreator.avatar.studio.TakeClock;

/**
 * Perform's "Sprite sheet" (the pilot's intake.bakeSheet, al-intake.js): the take baked to a sheet for Sprite Lab, VisLab and
 * Studio. As the pilot: 12 frames a second (fewer for a long take), at most 96 frames, 2.5 s of the character idling when there
 * is no take; one box round everything the performance reaches (a raised arm or a walk is not cut off) with 3% room, each frame
 * fitted into a 256 px cell on a see-through ground, cells in a near-square grid. Saved into the Joy folder as
 * {@code <name>.<C>x<R>.sprite.png} beside {@code <name>.sprite.json} in the pilot's schema.
 */
public final class TakeSheet {
    private static final String TAG = "TakeSheet";
    public static final int CELL = 256, MAX_FRAMES = 96, FPS = 12;
    static final double IDLE_SECONDS = 2.5;

    private TakeSheet() {
    }

    /** How many frames, how fast, and whether the take was too long to bake whole. */
    public static final class Plan {
        public final int n, fps;
        public final boolean cut, fromTake;
        public final double seconds;

        Plan(int n, int fps, boolean cut, boolean fromTake, double seconds) {
            this.n = n;
            this.fps = fps;
            this.cut = cut;
            this.fromTake = fromTake;
            this.seconds = seconds;
        }

        public int cols() {
            return (int) Math.ceil(Math.sqrt(n));
        }

        public int rows() {
            return (int) Math.ceil(n / (double) cols());
        }
    }

    /** The pilot's numbers for a take of {@code takeSeconds} (0 or less: no take, so it idles). */
    public static Plan plan(double takeSeconds) {
        boolean take = takeSeconds > 0;
        double dur = take ? takeSeconds : IDLE_SECONDS;
        int fps = FPS;
        if (dur * fps > MAX_FRAMES) fps = Math.max(4, (int) Math.floor(MAX_FRAMES / dur));
        int n = (int) Math.max(2, Math.min(MAX_FRAMES, Math.round(dur * fps)));
        return new Plan(n, fps, take && n / (double) fps < dur - 0.2, take, dur);
    }

    public interface Done {
        /** On the main thread: {@code rel} is the picture's place in the folder, or null when it could not be made. */
        void done(@Nullable String rel, Plan plan);
    }

    /** Bakes {@code take} (null: idling) of the saved character {@code ref} on a thread of its own. */
    public static void bake(Activity a, String ref, String name, @Nullable Take take, Done done) {
        final Plan plan = plan(take == null || take.n <= 0 ? 0 : TakeClock.lengthMs(take) / 1000.0);
        new Thread(() -> {
            String rel = null;
            try {
                rel = make(a, ref, name, take, plan);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "sprite sheet not made", e);
            }
            final String r = rel;
            a.runOnUiThread(() -> done.done(r, plan));
        }, "take-sheet").start();
    }

    private static String make(Activity a, String ref, String name, @Nullable Take take, Plan plan) throws Exception {
        CharacterLoader.Loaded l = CharacterLoader.load(a, ref);
        if (l == null || l.doc.w <= 0 || l.doc.h <= 0) return null;
        // the work picture holds the character with half its size again on every side, so a step or a reach out of its own box shows
        float s = Math.min(1f, 1024f / (2 * Math.max(l.doc.w, l.doc.h)));
        int ww = Math.round(2 * l.doc.w * s), wh = Math.round(2 * l.doc.h * s);
        Bitmap work = Bitmap.createBitmap(ww, wh, Bitmap.Config.ARGB_8888);
        Bitmap sheet = null;
        CharacterPoser p = CharacterPosers.get().forDoc(l.doc, new CharacterPictures(l.doc, l.beside));
        try {
            int[] px = new int[ww * wh];
            int x0 = ww, y0 = wh, x1 = -1, y1 = -1;
            p.rewind();
            for (int i = 0; i < plan.n; i++) {                                          // first pass: the box round everything
                draw(p, work, s, l.doc.w, l.doc.h, take, i, plan.fps);
                work.getPixels(px, 0, ww, 0, 0, ww, wh);
                for (int y = 0; y < wh; y++)
                    for (int x = 0, row = y * ww; x < ww; x++)
                        if ((px[row + x] >>> 24) > 8) {
                            if (x < x0) x0 = x;
                            if (x > x1) x1 = x;
                            if (y < y0) y0 = y;
                            if (y > y1) y1 = y;
                        }
            }
            if (x1 < x0) return null;                                                   // nothing drawn: no sheet to make
            float pad = Math.max(x1 - x0, y1 - y0) * 0.03f;
            RectF box = new RectF(x0 - pad, y0 - pad, x1 + 1 + pad, y1 + 1 + pad);
            float fit = Math.min(CELL / box.width(), CELL / box.height());
            int cols = plan.cols(), rows = plan.rows();
            sheet = Bitmap.createBitmap(cols * CELL, rows * CELL, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sheet);
            Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            p.rewind();
            for (int i = 0; i < plan.n; i++) {                                          // second pass: each frame into its cell
                draw(p, work, s, l.doc.w, l.doc.h, take, i, plan.fps);
                float cx = (i % cols) * CELL + CELL / 2f, cy = (i / cols) * CELL + CELL / 2f;
                float hw = box.width() * fit / 2f, hh = box.height() * fit / 2f;
                sc.drawBitmap(work, new Rect(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom)),
                        new RectF(cx - hw, cy - hh, cx + hw, cy + hh), smooth);
            }
            return save(a, name, sheet, plan);
        } finally {
            p.release();
            work.recycle();
            if (sheet != null) sheet.recycle();
        }
    }

    private static void draw(CharacterPoser p, Bitmap work, float s, int w, int h, @Nullable Take take, int i, int fps) {
        work.eraseColor(0);
        Canvas cv = new Canvas(work);
        cv.scale(s, s);
        cv.translate(w / 2f, h / 2f);
        Map<String, Object> sig = take == null ? null : TakeClock.sample(take, Math.round(i * 1000.0 / fps));
        p.draw(cv, sig, (i + 1) / (double) fps);                                         // (seconds must grow: the poser steps its springs)
    }

    private static String save(Activity a, String name, Bitmap sheet, Plan plan) throws Exception {
        JoyFolder jf = JoyFolderHome.open(a);
        if (jf == null) return null;
        String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, FileKind.SPRITE_SHEET);
        String base = ReadableNames.sanitize(name.isEmpty() ? "Character" : name);
        String json = jf.freeName(dir, base + FileKind.SPRITE_SHEET.ending());
        base = json.substring(0, json.length() - FileKind.SPRITE_SHEET.ending().length());   // (a free name for both files)
        String pic = jf.freeName(dir, SheetName.of(base, plan.cols(), plan.rows()));
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        sheet.compress(Bitmap.CompressFormat.PNG, 100, png);
        String picRel = Placement.join(dir, pic), jsonRel = Placement.join(dir, json);
        jf.writeAtomic(picRel, png.toByteArray());
        JSONArray frames = new JSONArray();
        for (int i = 0; i < plan.n; i++) frames.put(i);
        JSONObject preset = new JSONObject().put("id", "p1").put("name", plan.fromTake ? "take" : "idle").put("type", "loop")
                .put("fps", plan.fps).put("frames", frames);
        JSONObject out = new JSONObject().put("spriteSchemaVersion", 1).put("name", name).put("sheetUri", pic)
                .put("cols", plan.cols()).put("rows", plan.rows()).put("fps", plan.fps).put("pivotX", 0.5).put("pivotY", 0.5)
                .put("presets", new JSONArray().put(preset))
                .put("x_avatarstudio", new JSONObject().put("bakedFrom", plan.fromTake ? "take" : "idle").put("seconds", plan.n / (double) plan.fps));
        jf.writeAtomic(jsonRel, out.toString(2).replace("\\/", "/").getBytes(StandardCharsets.UTF_8));
        for (String rel : new String[]{picRel, jsonRel}) {
            JoyFs.Entry e = jf.fs.stat(rel);
            if (e != null) jf.index.put(rel, e.size, e.modified, null, null);
        }
        jf.saveIndex();
        return picRel;
    }
}
