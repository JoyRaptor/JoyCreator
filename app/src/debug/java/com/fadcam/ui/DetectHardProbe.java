package com.fadcam.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.util.Log;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.service.DigitalForensicsEventRecorder;
import com.fadcam.forensics.service.DigitalForensicsIndexer;
import com.fadcam.model.TrashItem;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.utils.TrashManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;

import cc.joycreator.takes.TakeFile;

/**
 * DEBUG BUILDS ONLY, throwaway emulator only (it fills Detect with made-up moments). Detect as someone really uses it: a night
 * of small movements, a take in two files, two films alike, a full phone, the app killed. The real recorder and index are given
 * what the camera's detector would give them. {@code tools/cloud/emulator/scripts/detect_hard.sh} walks it.
 * {@code -e room detect-hard --es do night|split|cut|picture|twins|feed|kept|many|back}; answers under tag DetectHard.
 */
final class DetectHardProbe {
    private static final String TAG = "DetectHard";
    private static final long BEAT = 1600;

    private final Context c;
    private final ForensicsDatabase db;
    private final Random dice = new Random(7);

    private DetectHardProbe(Context c) {
        this.c = c;
        this.db = ForensicsDatabase.getInstance(c);
    }

    static void run(Context c, Intent i) {
        String step = i.getStringExtra("do");
        new Thread(() -> {
            SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
            p.setDigitalForensicsEnabled(true);
            p.setDfEvidenceCollectionEnabled(true);
            p.setDfCaptureScope("both");
            try {
                DetectHardProbe d = new DetectHardProbe(c);
                switch (step == null ? "" : step) {
                    case "night": d.night(); break;
                    case "split": d.split(); break;
                    case "cut": d.cut(); break;
                    case "picture": d.picture(); break;
                    case "twins": d.twins(); break;
                    case "feed": d.feed(i.getIntExtra("frames", 100000)); break;
                    case "kept": d.kept(); break;
                    case "many": d.many(i.getIntExtra("count", 600)); break;
                    case "back": d.back(); break;
                    default: Log.e(TAG, "no step " + step);
                }
            } catch (Throwable e) {
                Log.e(TAG, "CHECK " + step + ": FAIL " + e, e);
            }
            Log.i(TAG, "done " + step);
        }, "DetectHard").start();
    }

    private static void check(String what, boolean ok, String more) {
        Log.i(TAG, "CHECK " + what + ": " + (ok ? "PASS" : "FAIL") + " (" + more + ")");
    }

    // ── what the detector gives ──

    private DetectionResult seen(String type, String name, float x, float y, float w, float h) {
        return new DetectionResult(1, name, type, 0.7f + 0.1f * dice.nextFloat(), x, y, w, h);
    }

    private static List<DetectionResult> just(DetectionResult d) { return Collections.singletonList(d); }

    private DetectionResult someone() { return seen("PERSON", "person", 0.5f, 0.5f, 0.3f, 0.6f); }

    private float shake(float by) { return (dice.nextFloat() - 0.5f) * 2 * by; }

    private byte[] frame(float x, float y) {
        Bitmap b = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        Canvas v = new Canvas(b);
        v.drawColor(Color.DKGRAY);
        Paint p = new Paint();
        p.setColor(Color.rgb(200, 120 + dice.nextInt(60), 90));
        v.drawCircle(x * 320, y * 180, 26, p);
        for (int k = 0; k < 6; k++) v.drawCircle(dice.nextInt(320), dice.nextInt(180), 5, p);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 80, o);
        b.recycle();
        return o.toByteArray();
    }

    private void give(DigitalForensicsEventRecorder r, String film, long at, List<DetectionResult> what) {
        DetectionResult d = what.get(0);
        r.onDetections(film, at, what, frame(d.centerX, d.centerY), false, 0, "landscape", false);
    }

    private static void wait(DigitalForensicsEventRecorder r) throws Exception {
        Field f = DigitalForensicsEventRecorder.class.getDeclaredField("ioExecutor");
        f.setAccessible(true);
        ((ExecutorService) f.get(r)).submit(() -> { }).get();
    }

    private int count(String sql, Object... with) {
        try (Cursor q = db.getOpenHelper().getReadableDatabase().query(sql, with)) {
            return q.moveToFirst() && !q.isNull(0) ? q.getInt(0) : -1;
        }
    }

    private static final String EVENTS = " FROM ai_event e JOIN media_asset m ON m.media_uid=e.media_uid WHERE m.current_uri=?";
    private static final String PICTURES = " FROM ai_event_snapshot s JOIN media_asset m ON m.media_uid=s.media_uid WHERE m.current_uri=?";

    private int moments(String film, String name) {
        return count("SELECT COUNT(*)" + EVENTS + " AND e.class_name=?", film, name);
    }

    private File filmFile(String name) throws Exception {
        File dir = new File(c.getExternalFilesDir(null), "Joy Creator/Camera/Back");
        dir.mkdirs();
        File f = new File(dir, name);
        if (!f.isFile()) copy(new File(c.getFilesDir(), "seed/take.mp4"), f);
        return f;
    }

    private static String link(File f) { return Uri.fromFile(f).toString(); }

    private static void copy(File from, File to) throws Exception {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    // ── the steps ──

    /** An hour: a cat that sits and stirs, and every ten minutes somebody crosses the picture. */
    private void night() throws Exception {
        String film = link(filmFile("TEST night.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        long began = System.currentTimeMillis();
        int looks = 0;
        for (long t = 0; t < 3_600_000; t += BEAT + dice.nextInt(500)) {
            List<DetectionResult> what = new ArrayList<>();
            if (dice.nextInt(20) > 0) {     // now and then the detector misses it
                what.add(seen("PET", "cat", 0.7f + shake(0.04f), 0.7f + shake(0.04f), 0.2f + shake(0.04f), 0.25f + shake(0.04f)));
            }
            long in = t % 600_000 - 300_000;
            if (in >= 0 && in < 14_000) what.add(seen("PERSON", "person", 0.1f + 0.8f * in / 14_000f, 0.5f, 0.2f, 0.6f));
            if (!what.isEmpty()) give(r, film, t, what);
            if (++looks % 50 == 0) wait(r);
        }
        r.flush(3_600_000);
        wait(r);
        int cats = moments(film, "cat"), persons = moments(film, "person"), pics = count("SELECT COUNT(*)" + PICTURES, film);
        int bare = count("SELECT COUNT(*) FROM ai_event e WHERE NOT EXISTS (SELECT 1 FROM ai_event_snapshot s WHERE s.event_uid=e.event_uid)");
        Log.i(TAG, "night: " + looks + " looks, " + (System.currentTimeMillis() - began) + " ms, " + pics + " pictures");
        check("a cat stirring for an hour is a few moments", cats >= 1 && cats <= 12, cats + " moments");
        check("each person crossing is one moment", persons == 6, persons + " moments for 6 people");
        check("an hour's pictures can be looked through", pics >= 30 && pics <= 700, pics + " pictures");
        check("every moment has a picture", bare == 0, bare + " without");
    }

    /** A take that goes on in a second file: the moment's place is counted in its own file. */
    private void split() throws Exception {
        String one = link(filmFile("TEST split 1.mp4")), two = link(filmFile("TEST split 2.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        for (long t = 0; t < 90_000; t += BEAT) give(r, t < 60_000 ? one : two, t, just(someone()));
        r.flush(90_000);
        wait(r);
        int at = count("SELECT MIN(e.start_ms)" + EVENTS, two), end = count("SELECT MAX(s.timeline_ms)" + PICTURES, two);
        check("a moment in the second file is counted from that file's start", at >= 0 && at <= 3000 && end <= 31_000,
                "from " + at + " ms, last picture " + end + " ms");
        String three = link(filmFile("TEST split 3.mp4"));     // another take, someone first seen well into it
        give(r, three, 65_000, just(someone()));
        r.flush(66_000);
        wait(r);
        at = count("SELECT MIN(e.start_ms)" + EVENTS, three);
        check("a new take is not taken for the next file", at == 65_000, "from " + at + " ms");
    }

    /**
     * The second file has its name only 1.5 s after the cut. What is seen in between arrives with the first file's name, and
     * belongs to the second: somebody all through, a dog only then, and a cat well before.
     */
    private void cut() throws Exception {
        String one = link(filmFile("TEST cut 1.mp4")), two = link(filmFile("TEST cut 2.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        for (long t = 40_000; t < 44_000; t += 500) give(r, one, t, just(seen("PET", "cat", 0.2f, 0.7f, 0.2f, 0.2f)));
        int had = 0;
        for (long t = 54_000; t < 66_000; t += 500) {
            if (t == 61_500) {
                wait(r);
                had = pictures(one) + pictures(two);
                r.onNextFile(two, 60_000);
                give(r, one, 61_400, just(someone()));      // a look that was under way when the name came
                wait(r);
                check("no picture is lost at the cut", pictures(one) + pictures(two) >= had, had + ", then " + (pictures(one) + pictures(two)));
            }
            List<DetectionResult> what = new ArrayList<>();
            what.add(someone());
            if (t >= 60_000 && t <= 61_000) what.add(seen("PET", "dog", 0.85f, 0.8f, 0.2f, 0.2f));
            give(r, t < 61_500 ? one : two, t, what);
        }
        r.flush(66_000);
        wait(r);
        int end = count("SELECT MAX(e.end_ms)" + EVENTS, one), last = count("SELECT MAX(s.timeline_ms)" + PICTURES, one);
        check("nothing lies past the first file's end", end <= 60_000 && last < 60_000, "last moment ends " + end + " ms, last picture " + last + " ms, of 60000");
        int dog = count("SELECT MIN(e.start_ms)" + EVENTS + " AND e.class_name='dog'", two);
        check("seen before the file had its name: it is in that file", moments(two, "dog") == 1 && moments(one, "dog") == 0 && dog >= 0 && dog <= 100,
                moments(two, "dog") + " there, " + moments(one, "dog") + " in the first, from " + dog + " ms");
        int from = count("SELECT MIN(e.start_ms)" + EVENTS + " AND e.class_name='person'", two);
        check("somebody across the cut is one moment in each file", moments(one, "person") == 1 && moments(two, "person") == 1 && from >= 0 && from <= 100,
                moments(one, "person") + " and " + moments(two, "person") + ", the second from " + from + " ms");
        check("what was long over stays", moments(one, "cat") == 1 && moments(two, "cat") == 0, moments(one, "cat") + " and " + moments(two, "cat"));
        int out = count("SELECT COUNT(*) FROM ai_event_snapshot s JOIN ai_event e ON e.event_uid=s.event_uid"
                + " JOIN media_asset m ON m.media_uid=e.media_uid WHERE m.current_uri IN (?,?)"
                + " AND (s.media_uid<>e.media_uid OR s.timeline_ms<e.start_ms OR s.timeline_ms>e.end_ms)", one, two);
        check("every picture lies in its own moment", out == 0, out + " do not");

        // Trash gives a picture back with only its name to go by: the name has to say the new place.
        String places = places(one, two);
        db.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM ai_event_snapshot WHERE media_uid IN (SELECT media_uid FROM media_asset WHERE current_uri IN (?,?))", new Object[]{one, two});
        com.fadcam.forensics.service.MomentRepair.run(c);
        check("put back from Trash they have the same places", !places.isEmpty() && places.equals(places(one, two)), places.split(" ").length + " pictures");
    }

    /** Pictures stand as in the film, are cut out where the thing is, and carry their time; a look nobody can read makes none. */
    private void picture() throws Exception {
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);      // red on the left, blue on the right
        b.eraseColor(Color.rgb(160, 0, 0));
        Paint blue = new Paint();
        blue.setColor(Color.rgb(0, 0, 160));
        new Canvas(b).drawRect(320, 0, 640, 360, blue);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 95, o);
        byte[] seen = o.toByteArray();
        one("portrait", seen, false, 90, "portrait", 1f, 1f, 360, 640, true, false);
        one("portrait, front camera", seen, true, 270, "portrait", 1f, 1f, 360, 640, true, true);
        one("landscape", seen, false, 90, "landscape", 1f, 1f, 640, 360, false, false);
        one("landscape, half as wide", seen, false, 90, "landscape", 0.5f, 0.5f, 320, 180, false, false);
        one("narrow", seen, false, 90, "landscape", 0.15f, 0.9f, 96, 324, false, false);
        String film = link(filmFile("TEST unreadable.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        r.onDetections(film, 0, just(someone()), new byte[]{1, 2, 3}, false, 90, "portrait", false);
        r.flush(1000);
        wait(r);
        check("a look nobody can read makes a moment and no picture", moments(film, "person") == 1 && pictures(film) == 0,
                moments(film, "person") + " moment, " + pictures(film) + " pictures");
    }

    private void one(String what, byte[] seen, boolean front, int sensor, String filmed, float w, float h, int wide, int high, boolean upright, boolean blueFirst) throws Exception {
        String film = link(filmFile("TEST picture " + what + ".mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        r.onDetections(film, 0, just(new DetectionResult(1, "person", "PERSON", 0.8f, 0.5f, 0.5f, w, h)), seen, front, sensor, filmed, false);
        r.flush(1000);
        wait(r);
        Bitmap p;
        try (Cursor q = db.getOpenHelper().getReadableDatabase().query("SELECT s.image_uri" + PICTURES, new Object[]{film})) {
            p = q.moveToFirst() ? BitmapFactory.decodeFile(Uri.parse(q.getString(0)).getPath()) : null;
        }
        if (p == null) {
            check("picture, " + what, false, "none");
            return;
        }
        try (FileOutputStream f = new FileOutputStream(new File(c.getExternalFilesDir(null), "TEST " + what + ".jpg"))) {
            p.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        int pw = p.getWidth(), ph = p.getHeight();
        int first = p.getPixel(upright ? pw / 2 : pw / 8, upright ? ph / 8 + 40 : ph / 2), last = p.getPixel(upright ? pw / 2 : pw * 7 / 8, upright ? ph * 7 / 8 : ph / 2);
        boolean right = blueFirst ? Color.blue(first) > 100 && Color.red(last) > 100 : Color.red(first) > 100 && Color.blue(last) > 100;
        int white = 0;
        for (int y = 0; y < 30; y++) for (int x = 0; x < pw; x++) if (Color.green(p.getPixel(x, y)) > 110) white++;
        check("picture, " + what, pw == wide && ph == high && right && white > 30, pw + "x" + ph + ", " + (right ? "right way round" : "wrong way round") + ", " + white + " points of stamp");
    }

    private int pictures(String film) { return count("SELECT COUNT(*)" + PICTURES, film); }

    private String places(String... films) {
        StringBuilder b = new StringBuilder();
        for (String film : films) {
            try (Cursor q = db.getOpenHelper().getReadableDatabase().query("SELECT s.snapshot_uid||':'||s.event_uid||':'||s.timeline_ms" + PICTURES + " ORDER BY 1", new Object[]{film})) {
                while (q.moveToNext()) b.append(q.getString(0)).append(' ');
            }
            b.append("/ ");
        }
        return b.toString();
    }

    /** Two films of one size and length: each keeps its own moments; a renamed film keeps them too. */
    private void twins() throws Exception {
        File a = filmFile("TEST twin a.mp4"), b = filmFile("TEST twin b.mp4");
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        for (long t = 0; t < 5000; t += BEAT) give(r, link(a), t, just(someone()));
        r.flush(6000);
        wait(r);
        DigitalForensicsIndexer x = new DigitalForensicsIndexer(c);
        x.index(just2(a));
        x.index(Arrays.asList(item(b), item(a)));
        check("two films alike each keep their own moments", moments(link(a), "person") >= 1 && moments(link(b), "person") == 0,
                moments(link(a), "person") + " and " + moments(link(b), "person"));
        File was = filmFile("TEST renamed before.mp4"), now = new File(was.getParentFile(), "TEST renamed after.mp4");
        try (FileOutputStream o = new FileOutputStream(was, true)) {    // a size of its own
            o.write(new byte[]{0, 0, 0, 16, 'f', 'r', 'e', 'e', 1, 2, 3, 4, 5, 6, 7, 8});
        }
        for (long t = 0; t < 5000; t += BEAT) give(r, link(was), t, just(someone()));
        r.flush(6000);
        wait(r);
        x.index(just2(was));
        int had = moments(link(was), "person");
        boolean moved = was.renameTo(now);
        x.index(Arrays.asList(item(a), item(b), item(now)));
        check("a renamed film keeps its moments", moved && had >= 1 && moments(link(now), "person") == had,
                had + ", then " + moments(link(now), "person"));
    }

    private static List<TakeFile> just2(File f) { return Collections.singletonList(item(f)); }

    private static TakeFile item(File f) { return new TakeFile(Uri.fromFile(f), f.getName(), f.length(), f.lastModified()); }

    /** Something new at every look, until told to stop: for a full phone and for being killed. */
    private void feed(int frames) throws Exception {
        String film = link(filmFile("TEST feed.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        long t = 0;
        for (int k = 0; k < frames; k++, t += 7000) {
            give(r, film, t, just(seen("PERSON", "person", 0.2f + 0.6f * dice.nextFloat(), 0.5f, 0.3f, 0.6f)));
            if (k % 10 == 0) wait(r);
        }
        r.flush(t);
        wait(r);
        Log.i(TAG, "fed " + frames + ": " + moments(film, "person") + " moments");
    }

    /** After a full phone or a kill: no half pictures, no picture Detect does not show, no moment still "going on". */
    private void kept() {
        List<File> pics = new ArrayList<>();
        pictures(new File(c.getExternalFilesDir(null), "FadCam/Forensics/Snapshots"), pics);
        int half = 0, lost = 0, none = 0, rows = 0;
        for (File f : pics) {
            if (!whole(f)) half++;
            else if (count("SELECT COUNT(*) FROM ai_event_snapshot WHERE image_uri=?", link(f)) == 0) {
                lost++;
                String[] n = f.getName().replace(".jpg", "").split("_");
                Log.i(TAG, "CHECK-note unlisted " + f.getName() + ", " + f.length() + " bytes, written "
                        + (System.currentTimeMillis() - f.lastModified()) / 1000 + " s ago; its moment known: "
                        + count("SELECT COUNT(*) FROM ai_event WHERE event_uid=?", n[0]) + ", its id listed: "
                        + count("SELECT COUNT(*) FROM ai_event_snapshot WHERE snapshot_uid=?", n[n.length - 1]));
            }
        }
        try (Cursor q = db.getOpenHelper().getReadableDatabase().query("SELECT image_uri FROM ai_event_snapshot")) {
            while (q.moveToNext()) {
                rows++;
                String p = Uri.parse(q.getString(0)).getPath();
                if (p == null || !new File(p).isFile()) none++;
            }
        }
        int open = count("SELECT COUNT(*) FROM ai_event WHERE status='OPEN'");
        check("no half pictures", half == 0, half + " of " + pics.size());
        check("no picture that Detect does not show", lost == 0, lost + " of " + pics.size());
        check("no moment without its picture file", none == 0, none + " of " + rows);
        check("no moment still going on", open == 0, open + " open");
    }

    private static void pictures(File in, List<File> out) {
        File[] kids = in.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) pictures(k, out);
            else out.add(k);
        }
    }

    private static boolean whole(File f) {
        if (f.length() < 4) return false;
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
            r.seek(f.length() - 2);
            if (r.read() != 0xFF || r.read() != 0xD9) return false;
        } catch (Exception e) {
            return false;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        return o.outWidth > 0;
    }

    /** Hundreds of moments at once, made as the recorder makes them. */
    private void many(int count) throws Exception {
        String film = link(filmFile("TEST many.mp4"));
        DigitalForensicsEventRecorder r = new DigitalForensicsEventRecorder(c);
        String[][] kinds = {{"PERSON", "person"}, {"PET", "dog"}, {"VEHICLE", "car"}, {"OBJECT", "bag"}};
        for (int k = 0; k < count; k++) {
            String[] w = kinds[k % 4];
            give(r, film, k * 60_000L, just(seen(w[0], w[1], 0.5f, 0.5f, 0.3f, 0.5f)));
            if (k % 10 == 0) wait(r);
        }
        r.flush(count * 60_000L);
        wait(r);
        int n = count("SELECT COUNT(*) FROM ai_event_snapshot");
        check("hundreds of moments are there", n >= count, n + " pictures");
    }

    /** What the Trash screen does with "Put back" for all of Detect's pictures. */
    private void back() {
        List<TrashItem> mine = new ArrayList<>();
        for (TrashItem t : TrashManager.loadTrashMetadata(c)) if (t.isForensicsEvidence()) mine.add(t);
        com.fadcam.utils.TrashStore.Restored r =
                TrashManager.restoreCounted(c, mine, TrashManager.RestoreDestination.INTERNAL_STORAGE);
        check("Trash gives all of them back", !mine.isEmpty() && r.back == mine.size(), r.back + " of " + mine.size());
    }
}
