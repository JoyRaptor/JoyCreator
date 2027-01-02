package com.fadcam.doc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocLayout;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The pictures a document shows, read from the Joy Creator folder before its page is laid out: the page then knows their
 * shapes and the drawer only copies pixels. Found the way Obsidian finds them: beside the document, then from the folder's
 * top, then by name anywhere inside it. Never from the network: a web picture shows its words. A picture that is not there
 * shows its words too. Immutable; safe to draw from any thread.
 */
public final class DocPictures implements DocLayout.Pictures {

    public static final DocPictures NONE = new DocPictures(Collections.emptyMap());

    private static final String TAG = "DocPictures";
    /** Longest side a picture is kept at: sharp across a page 960 px wide and in a 1080p film. */
    private static final int MAX_SIDE = 1600;
    private static final int MAX_FILE = 48 * 1024 * 1024;
    private static final int MAX_PICTURES = 200;
    /** What one document's pictures may take together: past about a dozen, each is kept a little smaller (12-24: 40 photos took 300 MB, the 41st was left out). */
    private static final long ROOM = 128L << 20;
    private static final int LEAST_SIDE = 480;
    private static final long RESCAN_MS = 60_000L;

    /** Decoded pictures by path, size and time; shared by every room, let go by the garbage collector once evicted. */
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) Math.max(8L << 20, Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 10))) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b.getAllocationByteCount();
        }
    };
    /** The last pictures read for a document, for a drawing that cannot wait (a JoyBrush board's export). */
    private static final LruCache<String, DocPictures> LAST = new LruCache<>(6);
    private static long lastScan;

    private final Map<String, Bitmap> bySource;

    private DocPictures(@NonNull Map<String, Bitmap> bySource) {
        this.bySource = bySource;
    }

    @Nullable
    public Bitmap bitmap(@Nullable String src) {
        return src == null ? null : bySource.get(src);
    }

    @Nullable
    @Override
    public float[] size(String src) {
        Bitmap b = bitmap(src);
        return b == null ? null : new float[]{b.getWidth(), b.getHeight()};
    }

    /** True when some line of {@code blocks} is a picture. */
    public static boolean wanted(@NonNull List<Block> blocks) {
        for (Block b : blocks) if (b.kind == Block.Kind.PICTURE) return true;
        return false;
    }

    /** What {@link #read} last found for this document; {@link #NONE} when it has not been read. */
    @NonNull
    public static DocPictures last(@Nullable String docRel) {
        DocPictures p = docRel == null ? null : LAST.get(docRel);
        return p == null ? NONE : p;
    }

    /** Read {@code blocks}' pictures. Blocks on the folder: call from {@link JoyFolderHome#io()} or an export's thread. */
    @WorkerThread
    @NonNull
    public static DocPictures read(@NonNull Context c, @NonNull String docRel, @NonNull List<Block> blocks) {
        if (!wanted(blocks)) { LAST.remove(docRel); return NONE; }
        JoyFolder jf = JoyFolderHome.open(c.getApplicationContext());
        if (jf == null) return last(docRel);
        Map<String, Bitmap> got = new HashMap<>();
        java.util.Set<String> all = new java.util.HashSet<>();
        for (Block b : blocks) if (b.kind == Block.Kind.PICTURE) all.add(b.src);
        final int side = sideFor(all.size());
        all.clear();
        for (Block b : blocks) {
            if (b.kind != Block.Kind.PICTURE || !all.add(b.src) || got.size() >= MAX_PICTURES) continue;      // a missing one is looked for once
            try {
                String at = find(jf, docRel, b.src);
                Bitmap bm = at == null ? null : load(jf, at, side);
                if (bm != null) got.put(b.src, bm);
                else Log.i(TAG, "picture not found or not readable: " + b.src);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "picture not read: " + b.src, e);
            }
        }
        DocPictures p = got.isEmpty() ? NONE : new DocPictures(got);
        LAST.put(docRel, p);
        return p;
    }

    /** Which files {@code blocks}' pictures are, with size and time: a page looks as it did while this is the same. Empty without pictures. */
    @WorkerThread
    @NonNull
    public static String stamp(@NonNull JoyFolder jf, @NonNull String docRel, @NonNull List<Block> blocks) throws java.io.IOException {
        StringBuilder b = new StringBuilder();
        java.util.Set<String> asked = new java.util.HashSet<>();
        for (Block x : blocks) {
            if (x.kind != Block.Kind.PICTURE || !asked.add(x.src)) continue;
            String at = find(jf, docRel, x.src);
            JoyFs.Entry e = at == null ? null : jf.fs.stat(at);
            b.append('|').append(e == null ? "gone" : at + ':' + e.size + '/' + e.modified);
        }
        return b.toString();
    }

    /** The longest side each of {@code n} pictures is kept at. */
    static int sideFor(int n) {
        return Math.max(LEAST_SIDE, Math.min(MAX_SIDE, (int) Math.sqrt(ROOM / 4.0 / Math.max(1, Math.min(n, MAX_PICTURES)))));
    }

    @Nullable
    private static String find(@NonNull JoyFolder jf, @NonNull String docRel, @NonNull String src) throws java.io.IOException {
        String s = src.trim();
        if (s.isEmpty() || s.matches("(?i)^[a-z][a-z0-9+.-]+:.*")) return null;              // http:, content:, file:
        if (s.indexOf('%') >= 0) {
            try { s = java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); } catch (Exception ignored) { }
        }
        int slash = docRel.lastIndexOf('/');
        String beside = tidy((slash < 0 ? "" : docRel.substring(0, slash + 1)) + s), top = tidy(s);
        for (String p : new String[]{beside, top}) {
            if (p == null) continue;
            JoyFs.Entry e = jf.fs.stat(p);
            if (e != null && !e.dir) return p;
        }
        String name = "/" + s.substring(s.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        String hit = named(jf, name);
        long now = android.os.SystemClock.elapsedRealtime();
        if (hit == null && (lastScan == 0 || now - lastScan > RESCAN_MS)) {                       // put there since the folder was last looked through
            lastScan = now;
            jf.index.scan(jf.fs);
            hit = named(jf, name);
        }
        return hit;
    }

    @Nullable
    private static String named(@NonNull JoyFolder jf, @NonNull String slashName) throws java.io.IOException {
        for (com.fadcam.joyfolder.FolderIndex.Item it : jf.index.items()) {
            String p = it.path;
            if (p.startsWith(JoyFolder.HIDDEN) || !("/" + p).toLowerCase(Locale.ROOT).endsWith(slashName)) continue;
            JoyFs.Entry e = jf.fs.stat(p);
            if (e != null && !e.dir) return p;
        }
        return null;
    }

    /** "Notes/../Pictures/a.png" to "Pictures/a.png"; null when it climbs out of the folder. */
    @Nullable
    static String tidy(@NonNull String path) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String part : path.replace('\\', '/').split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (out.isEmpty()) return null;
                out.remove(out.size() - 1);
            } else out.add(part);
        }
        return out.isEmpty() ? null : android.text.TextUtils.join("/", out);
    }

    @Nullable
    private static Bitmap load(@NonNull JoyFolder jf, @NonNull String rel, int most) throws java.io.IOException {
        JoyFs.Entry e = jf.fs.stat(rel);
        if (e == null || e.size > MAX_FILE) return null;
        String key = rel + "|" + e.size + "|" + e.modified + "|" + most;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        byte[] bytes = jf.readAll(rel);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int side = Math.max(o.outWidth, o.outHeight), sample = 1;
        while (side / (sample * 2) >= most) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (b == null) return null;
        Matrix m = upright(bytes);
        float k = Math.min(1f, most / (float) Math.max(b.getWidth(), b.getHeight()));
        if (k < 1f || !m.isIdentity()) {
            m.postScale(k, k);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        CACHE.put(key, b);
        return b;
    }

    /** A phone photo says which way up it was held; the page shows it that way. */
    @NonNull
    private static Matrix upright(@NonNull byte[] bytes) {
        Matrix m = new Matrix();
        try {
            int o = new ExifInterface(new ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90);
            else if (o == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180);
            else if (o == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270);
        } catch (Exception | LinkageError ignored) {
            // no such note in the file: as it is
        }
        return m;
    }
}
