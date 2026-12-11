package com.fadcam.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * DEBUG BUILDS ONLY. Three TEST moments in Detect, for a phone-queue look at Detect's Story Board on a real phone
 * (FLD-d; the emulator writes them with sqlite3 as root, a phone cannot). Every row and file is named {@code jctest-}
 * and {@link #cleanup} takes all of them away again, with their cards on Detect's board; nothing else is touched.
 *
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room detect-seed-test
 * adb shell am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room detect-pin-test
 * adb shell am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room detect-cleanup-test</pre>
 *
 * Logs under tag DetectTestSeed.
 */
final class DetectTestSeed {

    private static final String TAG = "DetectTestSeed";
    private static final String P = "jctest-";
    private static final String[][] MOMENTS = {
            {"PERSON", "person", "0.91", "1000", "#E0457B"},
            {"VEHICLE", "car", "0.78", "2500", "#4397FD"},
            {"PET", "dog", "0.66", "4000", "#F2B33D"},
    };

    private DetectTestSeed() {}

    static void seed(@NonNull Context c) {
        try {
            File dir = new File(c.getFilesDir(), "detect-test");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("no " + dir);
            SupportSQLiteDatabase db = ForensicsDatabase.getInstance(c).getOpenHelper().getWritableDatabase();
            long now = System.currentTimeMillis();
            db.execSQL("INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,"
                    + "first_seen_at,last_seen_at,link_status) VALUES (?,?,?,?,?,?,?,?)",
                    new Object[]{P + "m", "file://" + new File(dir, "TEST take.mp4").getAbsolutePath(), "TEST take.mp4",
                            1048576L, 6000L, now, now, "LINKED"});
            int n = 0;
            for (String[] m : MOMENTS) {
                n++;
                long at = now - n * 60000L, ms = Long.parseLong(m[3]);
                double conf = Double.parseDouble(m[2]);
                File pic = new File(dir, P + n + ".png");
                picture(pic, "TEST " + m[1], Color.parseColor(m[4]));
                db.execSQL("INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,"
                        + "confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,"
                        + "peak_confidence,media_missing) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        new Object[]{P + "e" + n, P + "m", m[0], m[1], ms, ms + 500L, conf, 1, at, at, at, 3, conf, 0});
                db.execSQL("INSERT OR REPLACE INTO ai_event_snapshot (snapshot_uid,event_uid,media_uid,captured_epoch_ms,"
                        + "timeline_ms,event_type,class_name,confidence,image_uri) VALUES (?,?,?,?,?,?,?,?,?)",
                        new Object[]{P + "s" + n, P + "e" + n, P + "m", at, ms, m[0], m[1], conf,
                                "file://" + pic.getAbsolutePath()});
            }
            Log.i(TAG, "seeded " + n + " TEST moments");
        } catch (Exception e) {
            Log.e(TAG, "not seeded: " + e);
        }
    }

    /**
     * Pins the three TEST moments to Detect's board with the same call Detect's batch sheet makes
     * ({@code StoryBoardDetect.pin}), for a phone whose screen cannot be read to walk the sheet.
     */
    static void pin(@NonNull Context c) {
        List<com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia> rows = new ArrayList<>();
        int n = 0;
        for (String[] m : MOMENTS) {
            n++;
            com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia r =
                    new com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia();
            r.snapshotUid = P + "s" + n; r.eventUid = P + "e" + n; r.mediaUid = P + "m";
            r.eventType = m[0]; r.className = m[1]; r.timelineMs = Long.parseLong(m[3]);
            rows.add(r);
        }
        int added = com.fadcam.ui.library.StoryBoardDetect.pin(c, rows);
        Log.i(TAG, "pinned " + added + " of " + rows.size());
    }

    static void cleanup(@NonNull Context c) {
        int cards = 0;
        try {
            JoyFolder jf = JoyFolderHome.open(c);
            if (jf != null) {
                for (StoryBoard b : StoryBoards.load(jf)) {
                    List<String> off = new ArrayList<>();
                    for (StoryBoard.Card k : b.cards()) {
                        if (k.snapshot != null && k.snapshot.startsWith(P)) off.add(k.id);
                    }
                    for (String id : off) if (b.remove(id)) cards++;
                    if (!off.isEmpty()) StoryBoards.save(jf, b);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "cards not taken off: " + e);
        }
        try {
            SupportSQLiteDatabase db = ForensicsDatabase.getInstance(c).getOpenHelper().getWritableDatabase();
            db.execSQL("DELETE FROM ai_event_snapshot WHERE snapshot_uid LIKE '" + P + "%'");
            db.execSQL("DELETE FROM ai_event WHERE event_uid LIKE '" + P + "%'");
            db.execSQL("DELETE FROM media_asset WHERE media_uid LIKE '" + P + "%'");
            File dir = new File(c.getFilesDir(), "detect-test");
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) if (!f.delete()) Log.w(TAG, "left " + f.getName());
            if (!dir.delete()) Log.w(TAG, "left the detect-test folder");
            Log.i(TAG, "cleaned: " + cards + " cards off the boards, TEST moments gone");
        } catch (Exception e) {
            Log.e(TAG, "not cleaned: " + e);
        }
    }

    /** A plain coloured picture with its name on it, so the board shows which is which. */
    private static void picture(@NonNull File f, @NonNull String label, int colour) throws Exception {
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(colour);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(64f);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(label, 320f, 200f, p);
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally {
            b.recycle();
        }
    }
}
