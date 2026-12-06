package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.SheetName;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.library.LibraryItem;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * SpriteLab's hero (HERO-1): the newest sprite sheet itself, decoded at its own resolution, with its own grid and frame
 * timing, as a {@link HeroSheetDrawable}. No video and no stretching: pixel art stays square, painted sheets smooth.
 * A sheet of one cell (a single picture, e.g. a character's cut-out) is shown the same way, sharp and whole, and the
 * lobby drifts slowly over it.
 *
 * <p>The grid and speed come from the sheet's project ({@code project.json}, its {@code spriteSheets} entry) or, for a
 * sheet in the Joy Creator folder, from its file name ({@link SheetName}). A frame sequence (separate pictures) is laid
 * into one sheet here and played the same way ({@link HeroPick#sequencePlan}: its frames, shrunk only as far as memory
 * and the GPU need).</p>
 */
public final class HeroSprite {

    private static final String TAG = "HeroClip";
    /** A bigger sheet is decoded at half size (it is still sharper than the card). */
    private static final long MAX_PIXELS = 16L * 1024 * 1024;
    /** No side of a laid-out sequence passes this: every GPU draws a picture this big in one go. */
    private static final int MAX_SIDE = 4096;

    private HeroSprite() {}

    /** Worker thread: the sheet as a live picture for the hero, or null (the hero drifts over its still instead). */
    @WorkerThread
    @Nullable
    public static HeroSheetDrawable read(@NonNull Context c, @NonNull LibraryItem part) {
        int cols = 0, rows = 0, frames = 0;
        float fps = SheetName.FPS;
        String picture = part.thumbSheet != null ? part.thumbSheet : part.thumb;
        try {
            if (part.clipFrames != null && part.clipFrames.size() > 1) return sequence(c, part.clipFrames, part.clipFps);
            if (part.projectId != null && part.partId != null) {
                SpriteSheet s = sheetOf(c, part.projectId, part.partId);
                if (s != null && !s.isSequence()) {
                    cols = s.getCols();
                    rows = s.getRows();
                    frames = s.cellCount();
                    if (s.getFps() > 0) fps = s.getFps();
                }
            }
            if (cols <= 0 || rows <= 0) {
                SheetName n = SheetName.parse(nameOf(picture));
                if (n == null) return null;
                cols = n.cols;
                rows = n.rows;
                frames = n.frames();
            }
            if (cols * rows < 1 || picture == null) return null;   // one cell: a single picture, shown sharp
            Bitmap sheet = decode(c, picture);
            if (sheet == null) return null;
            int fw = sheet.getWidth() / cols, fh = sheet.getHeight() / rows;
            long ms = Math.round(1000.0 / Math.max(1f, fps));
            return new HeroSheetDrawable(sheet, cols, rows, frames, new long[]{ms},
                    HeroPick.looksLikePixelArt(fw, fh));
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "the sprite hero was not read", e);
            return null;
        }
    }

    /** Separate pictures laid into one sheet (left to right, top to bottom), played at the clip's speed. */
    @Nullable
    private static HeroSheetDrawable sequence(@NonNull Context c, @NonNull java.util.List<String> pictures, float fps)
            throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        open(c, pictures.get(0), o);
        int[] plan = HeroPick.sequencePlan(o.outWidth, o.outHeight, pictures.size(), MAX_PIXELS, MAX_SIDE);
        int n = plan[0], cols = plan[2], rows = plan[3];
        if (n < 2) return null;
        o = new BitmapFactory.Options();
        o.inSampleSize = plan[1];
        o.inScaled = false;
        Bitmap first = open(c, pictures.get(0), o);
        if (first == null) return null;
        int fw = first.getWidth(), fh = first.getHeight();
        boolean pixelArt = HeroPick.looksLikePixelArt(fw, fh);
        Bitmap sheet = Bitmap.createBitmap(fw * cols, fh * rows, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas into = new android.graphics.Canvas(sheet);
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setFilterBitmap(!pixelArt);
        android.graphics.Rect cell = new android.graphics.Rect();
        int laid = 0;
        for (int i = 0; i < n; i++) {
            Bitmap f = i == 0 ? first : open(c, pictures.get(i), o);
            if (f == null) continue;                       // a missing picture is skipped, the rest still play
            int x = (laid % cols) * fw, y = (laid / cols) * fh;
            cell.set(x, y, x + fw, y + fh);                 // a frame of another size is fitted to the first's
            into.drawBitmap(f, null, cell, paint);
            f.recycle();
            laid++;
        }
        if (laid < 2) { sheet.recycle(); return null; }
        long ms = Math.round(1000.0 / Math.max(1f, fps > 0 ? fps : SheetName.FPS));
        return new HeroSheetDrawable(sheet, cols, rows, laid, new long[]{ms}, pixelArt);
    }

    @Nullable
    private static SpriteSheet sheetOf(@NonNull Context c, @NonNull String projectId, @NonNull String sheetId)
            throws Exception {
        File json = new File(new ProjectStorage(c).projectDir(projectId), "project.json");
        if (!json.isFile()) return null;
        String text;
        try (InputStream in = new FileInputStream(json)) {
            byte[] b = new byte[(int) json.length()];
            int n = 0;
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
            text = new String(b, 0, n, StandardCharsets.UTF_8);
        }
        if (!text.contains("\"spriteSheets\"")) return null;
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        if (!root.has("spriteSheets") || !root.get("spriteSheets").isJsonArray()) return null;
        for (JsonElement el : root.getAsJsonArray("spriteSheets")) {
            if (!el.isJsonObject()) continue;
            SpriteSheet s = SpriteSheet.fromJson(el.getAsJsonObject());
            if (sheetId.equals(s.getId())) return s;
        }
        return null;
    }

    @Nullable
    private static String nameOf(@Nullable String picture) {
        if (picture == null) return null;
        String p = picture.contains("://") ? Uri.parse(picture).getLastPathSegment() : picture;
        if (p == null) return null;
        int slash = p.lastIndexOf('/');
        return slash >= 0 ? p.substring(slash + 1) : p;
    }

    /** The sheet at its own size (half size above {@link #MAX_PIXELS}), never scaled smooth: pixels stay pixels. */
    @Nullable
    private static Bitmap decode(@NonNull Context c, @NonNull String picture) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        open(c, picture, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = (long) o.outWidth * o.outHeight > MAX_PIXELS ? 2 : 1;
        o.inScaled = false;
        return open(c, picture, o);
    }

    @Nullable
    private static Bitmap open(@NonNull Context c, @NonNull String picture, @NonNull BitmapFactory.Options o)
            throws Exception {
        if (!picture.contains("://")) return BitmapFactory.decodeFile(picture, o);
        Uri u = Uri.parse(picture);
        if ("file".equals(u.getScheme())) return BitmapFactory.decodeFile(u.getPath(), o);
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            return in == null ? null : BitmapFactory.decodeStream(in, null, o);
        }
    }
}
