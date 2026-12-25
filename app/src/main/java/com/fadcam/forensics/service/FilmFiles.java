package com.fadcam.forensics.service;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.dao.MediaAssetDao;
import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
import com.fadcam.forensics.domain.fingerprint.ForensicsMetadataUtils;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Set;

/** Whether the film a moment came from is still there. Call off the main thread. */
public final class FilmFiles {
    private FilmFiles() {}

    /** The film's id in Detect's store, noted there if it is new. Its size and length are only known when the take has ended. */
    static String note(MediaAssetDao dao, String link, long now) {
        MediaAssetEntity film = dao.findByCurrentUri(link);
        if (film != null) {
            film.lastSeenAt = now;
            dao.update(film);
            return film.mediaUid;
        }
        film = new MediaAssetEntity();
        film.mediaUid = java.util.UUID.randomUUID().toString();
        film.currentUri = link;
        film.displayName = MomentRules.nameOf(Uri.decode(link));
        film.categorySubtype = "UNKNOWN/UNKNOWN";
        film.firstSeenAt = film.lastSeenAt = now;
        film.linkStatus = "NEW";
        dao.insertIgnore(film);
        return film.mediaUid;
    }

    /** The app itself renamed or moved a film: its moments go along. */
    public static void renamed(Context c, Uri from, Uri to) {
        if (from == null || to == null || from.equals(to)) return;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                ForensicsDatabase.getInstance(app).mediaAssetDao().moved(from.toString(), to.toString());
            } catch (RuntimeException e) {
                FLog.w("FilmFiles", "Detect was not told now; the next listing finds it", e);
            }
        }, "DetectRenamed").start();
    }

    /** A take has ended: its finished size and length are noted, so that it is known again under another name. */
    static void measureSoon(Context c, Set<String> films) {
        if (films.isEmpty()) return;
        Thread t = new Thread(() -> {
            long at = 0;
            for (long look : new long[]{3000, 8000, 30_000, 120_000}) {      // it may still be being finished
                SystemClock.sleep(look - at);
                at = look;
                for (String uid : films) {
                    try {
                        measure(c, uid);
                    } catch (RuntimeException e) {
                        FLog.w("FilmFiles", "Not measured now", e);
                    }
                }
            }
        }, "DetectMeasure");
        t.setDaemon(true);
        t.start();
    }

    private static void measure(Context c, String uid) {
        MediaAssetDao dao = ForensicsDatabase.getInstance(c).mediaAssetDao();
        MediaAssetEntity film = dao.findByMediaUid(uid);
        if (film == null) return;
        long bytes;
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(Uri.parse(film.currentUri), "r")) {
            bytes = f == null ? 0 : f.getStatSize();
        } catch (Exception e) {
            return;                         // renamed already: the listing knows it by when it began
        }
        if (bytes <= 0 || bytes == film.sizeBytes) return;
        long ms = ForensicsMetadataUtils.extractDurationMs(c, Uri.parse(film.currentUri));
        if (ms > 0) dao.measured(uid, bytes, ms);
    }

    public static boolean gone(Context c, String link) {
        if (link == null || link.isEmpty()) return true;
        Uri u = Uri.parse(link);
        if (!"content".equalsIgnoreCase(u.getScheme())) {
            String path = u.getPath();
            return path == null || !new File(path).exists();
        }
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(u, "r")) {
            return f == null;
        } catch (FileNotFoundException | SecurityException e) {
            return true;
        } catch (Exception e) {
            return false;               // could not be asked: not called gone
        }
    }
}
