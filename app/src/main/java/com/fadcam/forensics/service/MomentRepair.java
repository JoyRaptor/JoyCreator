package com.fadcam.forensics.service;

import android.content.Context;
import android.net.Uri;

import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.entity.AiEventEntity;
import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
import com.fadcam.forensics.data.local.entity.AiEventSnapshotEntity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * Puts Detect right after the app was killed or the phone was full, and lists again the pictures put back from Trash: every whole
 * picture in Detect's folder is shown. Deletes nothing but files never finished. Call off the main thread.
 */
public final class MomentRepair {
    private MomentRepair() {}

    /** The end of a picture's name while it is being written. */
    static final String PART = ".part";
    /** A picture is written in far less than this. */
    private static final long WRITING_MS = 12_000;

    public static void run(Context c) {
        ForensicsDatabase db = ForensicsDatabase.getInstance(c);
        for (String uid : db.aiEventDao().openUids()) {
            if (!DigitalForensicsEventRecorder.FOLLOWED.contains(uid)) db.aiEventDao().close(uid);
        }
        File ext = c.getExternalFilesDir(null);
        if (ext == null) return;
        Set<String> listed = new HashSet<>(db.aiEventSnapshotDao().getAllUids());
        int back = 0;
        for (File day : kids(new File(ext, "FadCam/Forensics/Snapshots"))) {
            for (File film : kids(day)) {
                for (File f : kids(film)) if (listAgain(db, f, listed)) back++;
            }
        }
        if (back > 0) FLog.i("MomentRepair", back + " pictures listed again");
    }

    private static boolean listAgain(ForensicsDatabase db, File f, Set<String> listed) {
        if (f.getName().endsWith(PART)) {
            if (System.currentTimeMillis() - f.lastModified() > WRITING_MS) f.delete();
            return false;
        }
        MomentRules.PictureName n = MomentRules.PictureName.read(f.getName());
        if (n == null || listed.contains(n.picture)) return false;
        byte[] jpeg = read(f);
        if (jpeg == null || !MomentRules.wholeJpeg(jpeg)) {
            FLog.w("MomentRepair", "Not listed, not a whole picture: " + f.getName());
            return false;
        }
        AiEventEntity e = db.aiEventDao().findByUid(n.moment);
        if (e == null) e = momentAgain(db, f, n);
        else if (MADE_AGAIN.equals(e.alertChannel)) stretch(db, e, f, n);
        AiEventSnapshotEntity s = new AiEventSnapshotEntity();
        s.snapshotUid = n.picture;
        s.eventUid = e.eventUid;
        s.mediaUid = e.mediaUid;
        s.timelineMs = n.ms;
        s.capturedEpochMs = e.firstSeenEpochMs + Math.max(0, n.ms - e.startMs);
        s.eventType = e.eventType;
        s.className = e.className;
        s.confidence = e.peakConfidence;
        s.bboxNorm = e.bboxNorm;
        s.imageUri = Uri.fromFile(f).toString();
        s.sha256 = DigitalForensicsEventRecorder.sha256(jpeg);
        db.aiEventSnapshotDao().upsert(s);
        return true;
    }

    private static final String MADE_AGAIN = "made-again";

    /** The store lost this moment: what its picture still says. Its film is known if the film's line is. */
    private static AiEventEntity momentAgain(ForensicsDatabase db, File f, MomentRules.PictureName n) {
        String film = f.getParentFile().getName();
        if (db.mediaAssetDao().findByMediaUid(film) == null) {
            MediaAssetEntity m = new MediaAssetEntity();
            m.mediaUid = film;
            m.currentUri = "";
            m.firstSeenAt = m.lastSeenAt = f.lastModified();
            m.linkStatus = "NEW";
            db.mediaAssetDao().insertIgnore(m);
        }
        AiEventEntity e = new AiEventEntity();
        e.eventUid = n.moment;
        e.mediaUid = film;
        e.eventType = "OBJECT";
        e.className = "object";
        e.startMs = e.endMs = n.ms;
        e.firstSeenEpochMs = e.lastSeenEpochMs = e.detectedAtEpochMs = f.lastModified();
        e.sampleCount = 1;
        e.status = "CLOSED";
        e.alertChannel = MADE_AGAIN;
        db.aiEventDao().insertIgnore(e);
        FLog.i("MomentRepair", "Its moment was not known, and is made again: " + f.getName());
        return e;
    }

    private static void stretch(ForensicsDatabase db, AiEventEntity e, File f, MomentRules.PictureName n) {
        long began = Math.min(e.firstSeenEpochMs, f.lastModified()), ended = Math.max(e.lastSeenEpochMs, f.lastModified());
        e.startMs = Math.min(e.startMs, n.ms);
        e.endMs = Math.max(e.endMs, n.ms);
        e.firstSeenEpochMs = began;
        e.lastSeenEpochMs = e.detectedAtEpochMs = ended;
        e.sampleCount++;
        db.aiEventDao().update(e);
    }

    private static byte[] read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream((int) f.length());
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static File[] kids(File dir) {
        File[] k = dir.listFiles();
        return k == null ? new File[0] : k;
    }
}
