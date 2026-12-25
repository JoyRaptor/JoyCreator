package com.fadcam.forensics.service;

import android.content.Context;
import android.net.Uri;

import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.entity.AiEventEntity;
import com.fadcam.forensics.data.local.entity.AiEventSnapshotEntity;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What was seen in a take after a cut and before the next file had its name: it was put down for the file before the cut, past
 * that file's end, and is moved to the file it is in. A moment that lies across the cut is one in each file. Off the main thread.
 *
 * <p>A picture's line is taken away, its file gets the name of its new place, and the line is written anew: killed anywhere in
 * between, {@link MomentRepair} lists the picture again from its name.</p>
 */
final class CutMoments {

    /** Where a moment (or the part of it after the cut) is now, and how many pictures it has there. */
    static final class Moved {
        final AiEventEntity event;
        final int pictures;

        Moved(AiEventEntity event, int pictures) {
            this.event = event;
            this.pictures = pictures;
        }
    }

    private final ForensicsDatabase db;
    private final long cutMs;
    private final List<AiEventEntity> after = new ArrayList<>();

    CutMoments(Context c, String film, long cutMs) {
        this.db = ForensicsDatabase.getInstance(c);
        this.cutMs = cutMs;
        for (AiEventEntity e : db.aiEventDao().getByMediaUid(film)) if (e.endMs >= cutMs) after.add(e);
    }

    boolean any() { return !after.isEmpty(); }

    /** By the moment's id as it was. {@code followed}: the moments being followed now, which the repair leaves open. */
    Map<String, Moved> moveTo(String film, String filmUri, Set<String> followed) {
        Map<String, Moved> out = new HashMap<>();
        for (AiEventEntity e : after) {
            String was = e.eventUid;
            List<AiEventSnapshotEntity> pictures = new ArrayList<>();
            int all = 0;
            for (AiEventSnapshotEntity p : db.aiEventSnapshotDao().getByEventUid(was, Integer.MAX_VALUE)) {
                all++;
                if (p.timelineMs >= cutMs) pictures.add(p);
            }
            if (e.startMs < cutMs) {
                AiEventEntity first = db.aiEventDao().findByUid(was);
                int looks = Math.max(1, Math.round(e.sampleCount * (e.endMs - cutMs) / (float) Math.max(1, e.endMs - e.startMs)));
                first.endMs = cutMs;
                first.sampleCount = Math.max(1, e.sampleCount - looks);
                first.lastSeenEpochMs = first.detectedAtEpochMs = e.firstSeenEpochMs + cutMs - e.startMs;
                first.status = "CLOSED";
                e.eventUid = UUID.randomUUID().toString();
                e.firstSeenEpochMs += cutMs - e.startMs;
                e.sampleCount = looks;
                e.startMs = cutMs;
                if (followed.contains(was)) followed.add(e.eventUid);
                db.aiEventDao().update(first);
                if (pictures.isEmpty() && !followed.contains(was)) continue;       // over, and nothing to show for the rest
            }
            e.mediaUid = film;
            e.startMs -= cutMs;
            e.endMs -= cutMs;
            e.thumbnailRef = MomentRules.instant(filmUri, e.startMs);
            if (e.eventUid.equals(was)) db.aiEventDao().update(e); else db.aiEventDao().insertIgnore(e);
            for (AiEventSnapshotEntity p : pictures) move(p, e.eventUid, film);
            out.put(was, new Moved(e, pictures.size()));
        }
        FLog.i("CutMoments", out.size() + " moments seen after the cut are now in the next file");
        return out;
    }

    private void move(AiEventSnapshotEntity p, String moment, String film) {
        db.aiEventSnapshotDao().deleteBySnapshotUid(p.snapshotUid);
        p.eventUid = moment;
        p.mediaUid = film;
        p.timelineMs -= cutMs;
        File was = new File(String.valueOf(Uri.parse(String.valueOf(p.imageUri)).getPath()));
        File dir = was.getParentFile() == null ? null : new File(was.getParentFile().getParentFile(), film);
        if (dir != null && (dir.isDirectory() || dir.mkdirs())) {
            File now = new File(dir, MomentRules.PictureName.of(moment, p.timelineMs, p.snapshotUid));
            if (was.renameTo(now)) p.imageUri = Uri.fromFile(now).toString();
        }
        db.aiEventSnapshotDao().upsert(p);
    }
}
