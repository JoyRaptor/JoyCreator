package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.LimbOps;

/**
 * What the impatient tests share (edge hunt 12-24): characters holding squares of a pure colour, where those squares are in a picture
 * of the stage and in a frame of Studio's film, and the way from a room to that film.
 */
abstract class ImpatientChecks extends EdgeChecks {
    static final int LIME = 0xFF00FF00, YELLOW = 0xFFFFFF00, BLUE = 0xFF0000FF;
    private final List<String> projects = new ArrayList<>(), films = new ArrayList<>();

    static String fresh(String word) { return word + " " + Long.toString(System.nanoTime() / 1000 % 100000000L, 36); }

    static CharacterDoc character(String name) throws Exception {
        JSONObject j = CharacterAssets.load(Emu.ins().getTargetContext(), CharacterAssets.TOPPS).json;
        j.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        j.put("name", name);
        j.remove("demo");
        return CharacterDoc.parse(j.toString());
    }

    static byte[] square(int colour, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        b.recycle();
        return o.toByteArray();
    }

    /** A square of this colour carried by the end of that limb, as "In its hand" puts one there. */
    static String hold(JSONObject doc, String role, int colour, int side) throws JSONException {
        String url = "data:image/png;base64," + android.util.Base64.encodeToString(square(colour, side, side), android.util.Base64.NO_WRAP);
        return LimbOps.addRider(doc, byRole(doc.getJSONObject("root"), role).getString("id"), "Square " + role, side, side, url, new java.util.Random());
    }

    static JSONObject byRole(JSONObject n, String role) {
        if (role.equals(n.optString("role"))) return n;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject f = k.optJSONObject(i) == null ? null : byRole(k.optJSONObject(i), role);
            if (f != null) return f;
        }
        return null;
    }

    static int parts(JSONObject n) {
        int c = 1;
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) c += parts(k.optJSONObject(i));
        return c;
    }

    /** All of a character but its pictures and when it was saved, the same text whatever order its keys stand in. */
    static String tree(JSONObject doc) {
        StringBuilder b = new StringBuilder();
        for (String k : sorted(doc)) if (!k.equals("pictures") && !k.equals("edited") && !k.equals("spare")) b.append(k).append(':').append(text(doc.opt(k))).append(',');
        return b.toString();
    }

    private static TreeSet<String> sorted(JSONObject o) {
        TreeSet<String> s = new TreeSet<>();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) s.add(it.next());
        return s;
    }

    private static String text(Object v) {
        StringBuilder b = new StringBuilder();
        if (v instanceof JSONObject) {
            for (String k : sorted((JSONObject) v)) b.append(k).append(':').append(text(((JSONObject) v).opt(k))).append(',');
            return "{" + b + "}";
        }
        if (v instanceof JSONArray) {
            for (int i = 0; i < ((JSONArray) v).length(); i++) b.append(text(((JSONArray) v).opt(i))).append(',');
            return "[" + b + "]";
        }
        return v instanceof Number ? String.valueOf(((Number) v).doubleValue()) : String.valueOf(v);
    }

    /** Every drawing of the character has its picture in the file. */
    static String withoutPicture(JSONObject doc) {
        List<String> miss = new ArrayList<>();
        look(doc.optJSONObject("root"), doc.optJSONObject("pictures"), miss);
        return miss.isEmpty() ? "" : miss.toString();
    }

    private static void look(JSONObject n, JSONObject pics, List<String> miss) {
        if ("art".equals(n.optString("type")) && (pics == null || pics.optString(n.optString("img")).isEmpty())) miss.add(n.optString("name"));
        JSONArray k = n.optJSONArray("kids");
        for (int i = 0; k != null && i < k.length(); i++) if (k.optJSONObject(i) != null) look(k.optJSONObject(i), pics, miss);
    }

    /** On the folder's thread, after everything that waits there. */
    static void io(Step s) throws Exception {
        Throwable[] bad = {null};
        JoyFolderHome.io().submit(() -> {
            try {
                s.run();
            } catch (Throwable t) {
                bad[0] = t;
            }
        }).get(90, TimeUnit.SECONDS);
        if (bad[0] != null) throw new Exception(bad[0]);
    }

    // ── where the colours are ──

    /** The middle (x, y, in shares of the picture) and the share of it that is this pure colour; null when there is hardly any. */
    static double[] at(Bitmap b, int colour, Rect in) {
        float[] want = new float[3], hsv = new float[3];
        Color.colorToHSV(colour, want);
        double sx = 0, sy = 0;
        int n = 0, step = Math.max(1, b.getWidth() / 700), all = 0;
        for (int y = in.top; y < in.bottom; y += step) for (int x = in.left; x < in.right; x += step) {
            all++;
            Color.colorToHSV(b.getPixel(x, y), hsv);
            if (hsv[1] < .85f || hsv[2] < .75f || Math.abs(hsv[0] - want[0]) > 12) continue;
            sx += x;
            sy += y;
            n++;
        }
        return n < 12 ? null : new double[]{(sx / n - in.left) / in.width(), (sy / n - in.top) / in.height(), n / (double) all};
    }

    static double[] at(Bitmap b, int colour) { return at(b, colour, new Rect(0, 0, b.getWidth(), b.getHeight())); }

    static String said(double[] p) { return p == null ? "nowhere" : String.format(Locale.ROOT, "%.3f,%.3f (%.2f%%)", p[0], p[1], p[2] * 100); }

    /** The third point seen from the first two (the line between them being 1 long), and the second one's area against that line. */
    static double[] shape(double[][] at, int w, int h) {
        double ax = at[0][0] * w, ay = at[0][1] * h, bx = at[1][0] * w - ax, by = at[1][1] * h - ay, cx = at[2][0] * w - ax, cy = at[2][1] * h - ay, l = bx * bx + by * by;
        return new double[]{(cx * bx + cy * by) / l, (cy * bx - cx * by) / l, at[1][2] * w * h / l};
    }

    // ── Studio and its film ──

    /** Studio, once its project has this many layers of characters or sprites. */
    FaditorEditorActivity studio(int layers) throws Exception {
        FaditorEditorActivity[] a = {null};
        until(90_000, () -> {
            Activity r = Emu.resumed();
            if (!(r instanceof FaditorEditorActivity)) return false;
            try {
                FaditorProject p = (FaditorProject) get(r, "project");
                if (p == null || p.getTimeline().getSpriteOverlays().size() < layers) return false;
            } catch (Exception e) {
                return false;
            }
            a[0] = (FaditorEditorActivity) r;
            return true;
        });
        if (a[0] == null) throw new AssertionError("Studio did not open with " + layers + " layers");
        Emu.sleep(4000);
        projects.add(((FaditorProject) get(a[0], "project")).getId());
        return a[0];
    }

    /** One frame of the film Studio's own exporter makes of its project, and the film's size in {@code wh}. */
    Bitmap film(FaditorEditorActivity a, long ms, String name, int[] wh) throws Exception {
        if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;   // (AVA-y, the emulator only)
        AtomicReference<String> at = new AtomicReference<>();
        File f = AvatarKeyVideoTest.export(app, (FaditorProject) get(a, "project"), at);
        films.add(at.get());
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            long dur = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            Bitmap b = r.getFrameAtTime(Math.min(ms, Math.max(0, dur - 60)) * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("no frame in the film");
            if (wh != null) {
                wh[0] = b.getWidth();
                wh[1] = b.getHeight();
            }
            check(true, name + ": the film is " + b.getWidth() + " x " + b.getHeight() + ", " + dur + " ms");
            Emu.save(b, new File(out, name + "-film.png"));
            return b;
        } finally {
            r.release();
        }
    }

    /** This test's films and projects go to the folder's Trash. */
    void clean() {
        for (String at : films) {
            try {
                if (at != null && Emu.folderPathOf(app, at) != null) Emu.trashExported(app, at);
                else if (at != null && !at.startsWith("content://")) new File(at.startsWith("file://") ? android.net.Uri.parse(at).getPath() : at).delete();
            } catch (Exception e) {
                android.util.Log.w(Emu.TAG, "film left: " + at, e);
            }
        }
        for (String id : projects) {
            Thread t = new Thread(() -> new ProjectStorage(app).delete(id));
            t.start();
            try {
                t.join(30_000);
            } catch (InterruptedException ignored) {
            }
        }
    }
}
