package oldstore;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Throwaway: databases really made by each old version's own classes. */
public final class Maker {
    public static void run(Context c) {
        new Thread(() -> {
            try {
                make(c, oldstore.v1.ForensicsDatabase.class, 1);
                make(c, oldstore.v2.ForensicsDatabase.class, 2);
                make(c, oldstore.v3.ForensicsDatabase.class, 3);
                make(c, oldstore.v4.ForensicsDatabase.class, 4);
                make(c, oldstore.v5.ForensicsDatabase.class, 5);
                Log.i("OldStores", "done all");
            } catch (Throwable t) {
                Log.e("OldStores", "FAILED", t);
            }
        }).start();
    }

    private static <T extends RoomDatabase> void make(Context c, Class<T> k, int v) throws Exception {
        String name = "old-v" + v + ".db";
        c.deleteDatabase(name);
        T r = Room.databaseBuilder(c, k, name).build();
        SupportSQLiteDatabase d = r.getOpenHelper().getWritableDatabase();
        String[] types = {"PERSON", "PET", "VEHICLE", "OBJECT"}, names = {"person", "cat", "car", "bag"};
        long t0 = 1770000000000L;
        for (int m = 0; m < 6; m++) {
            long film = t0 + m * 3600000L;
            ContentValues x = new ContentValues();
            x.put("media_uid", "film-" + m);
            x.put("current_uri", "file:///storage/emulated/0/TEST/old film " + m + ".mp4");
            x.put("display_name", "old film " + m + " \u00fc'\"%.mp4");
            x.put("category_subtype", "CAMERA/BACK");
            x.put("size_bytes", 1000003L * (m + 1));
            x.put("duration_ms", 600000L + m);
            x.put("first_seen_at", film);
            x.put("last_seen_at", film + 5);
            x.put("link_status", "NEW");
            d.insert("media_asset", SQLiteDatabase.CONFLICT_ABORT, x);
            for (int e = 0; e < 50; e++) {
                String id = "moment-" + m + "-" + e;
                long at = e * 10000L;
                ContentValues y = new ContentValues();
                y.put("event_uid", id);
                y.put("media_uid", "film-" + m);
                y.put("event_type", types[e % 4]);
                y.put("start_ms", at);
                y.put("end_ms", at + 4000);
                y.put("confidence", 0.5f + e / 200f);
                y.put("bbox_norm", "0.5,0.5,0.2,0.4");
                y.put("priority", e % 4);
                y.put("thumbnail_ref", "file:///storage/emulated/0/TEST/old film " + m + ".mp4#t=" + e * 10);
                if (v >= 2) y.put("detected_at_epoch_ms", film + at + 4000);
                if (v >= 3) y.put("class_name", names[e % 4]);
                if (v >= 5) {
                    y.put("status", "CLOSED");
                    y.put("first_seen_epoch_ms", film + at);
                    y.put("last_seen_epoch_ms", film + at + 4000);
                    y.put("sample_count", 3);
                    y.put("peak_confidence", 0.9f);
                    y.put("media_missing", 0);
                }
                d.insert("ai_event", SQLiteDatabase.CONFLICT_ABORT, y);
                if (v < 5) continue;
                for (int s = 0; s < 3; s++) {
                    long ms = at + s * 1000L;
                    String pic = "picture-" + m + "-" + e + "-" + s;
                    ContentValues z = new ContentValues();
                    z.put("snapshot_uid", pic);
                    z.put("event_uid", id);
                    z.put("media_uid", "film-" + m);
                    z.put("captured_epoch_ms", film + ms);
                    z.put("timeline_ms", ms);
                    z.put("event_type", types[e % 4]);
                    z.put("class_name", names[e % 4]);
                    z.put("confidence", 0.8f);
                    z.put("image_uri", "file:///storage/emulated/0/TEST/none/" + id + "_" + ms + "_" + pic + ".jpg");
                    d.insert("ai_event_snapshot", SQLiteDatabase.CONFLICT_ABORT, z);
                }
            }
        }
        File db = c.getDatabasePath(name), out = c.getExternalFilesDir("oldstores");
        copy(db, new File(out, "live-v" + v + ".db"));      // as a killed app leaves it: rows still in the -wal
        File wal = new File(db.getPath() + "-wal");
        if (wal.length() > 0) copy(wal, new File(out, "live-v" + v + ".db-wal"));
        try (Cursor q = d.query("PRAGMA wal_checkpoint(TRUNCATE)")) {
            q.moveToFirst();
        }
        r.close();
        copy(db, new File(out, "v" + v + ".db"));
        Log.i("OldStores", "made v" + v + ", " + db.length() + " bytes");
    }

    private static void copy(File from, File to) throws Exception {
        try (InputStream in = new FileInputStream(from); OutputStream o = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
    }
}
