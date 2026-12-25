package com.fadcam.forensics.service;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.entity.AiEventEntity;
import com.fadcam.forensics.data.local.entity.AiEventSnapshotEntity;
import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Writes down what Detect sees while a film is being recorded: moments, and pictures of them. What is one moment and which
 * pictures are kept is {@link MomentRules}; how a picture is made is {@link MomentPicture}. The recorder calls it from any thread
 * and never waits for it: all the work is done one after the other on a thread of its own.
 */
public class DigitalForensicsEventRecorder {

    private static final String TAG = "DetectWriter";

    /** The moments being followed right now; any other one still open was cut off by a kill (MomentRepair). */
    static final Set<String> FOLLOWED = ConcurrentHashMap.newKeySet();

    private final Context app;
    private final SharedPreferencesManager prefs;
    private final ForensicsDatabase db;
    private final MomentRules.FilmClock filmClock = new MomentRules.FilmClock();
    private final ExecutorService ioExecutor = oneThread();

    // Only touched on ioExecutor:
    private final List<Following> following = new ArrayList<>();
    /** The films of this take that something was seen in. */
    private final Set<String> films = new HashSet<>();

    /** A moment that is still going on. */
    private static final class Following {
        final AiEventEntity moment = new AiEventEntity();
        MomentRules.Place place;
        /** Found in the look being worked on. */
        boolean seenNow;
        // its pictures
        int pictures, still;
        long pictureMs, pictureLook;
        float pictureSure;
        MomentRules.Place picturePlace;
    }

    public DigitalForensicsEventRecorder(Context context) {
        app = context.getApplicationContext();
        prefs = SharedPreferencesManager.getInstance(app);
        db = ForensicsDatabase.getInstance(app);
    }

    /** One thread, gone again when there has been nothing to do for a while. */
    private static ExecutorService oneThread() {
        ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                r -> new Thread(r, "DetectWriter"));
        one.allowCoreThreadTimeOut(true);
        return one;
    }

    // ── what the recorder says ──

    /**
     * One look of the detector.
     *
     * @param timelineMs           how far into the take
     * @param detections           what was found, places 0..1 in the camera's picture
     * @param snapshotJpeg         the camera's picture, as the camera holds it
     * @param recordingOrientation "portrait" or "landscape", as the film is recorded
     * @param mirrorHorizontally   not used: pictures stand as in the film, never as in a mirror
     */
    public void onDetections(String mediaUri, long timelineMs, @Nullable List<DetectionResult> detections, @Nullable byte[] snapshotJpeg,
                             boolean frontCamera, int sensorOrientationDegrees, @Nullable String recordingOrientation,
                             boolean mirrorHorizontally) {
        if (!prefs.isDigitalForensicsEnabled() || !prefs.isDfEvidenceCollectionEnabled()) return;
        if (mediaUri == null || mediaUri.isEmpty() || detections == null || detections.isEmpty()) return;
        MomentRules.Spot spot = filmClock.at(mediaUri, Math.max(0L, timelineMs));
        List<DetectionResult> wanted = wanted(detections);
        if (wanted.isEmpty()) return;
        long now = System.currentTimeMillis();
        int turn = MomentRules.turn(recordingOrientation, sensorOrientationDegrees, frontCamera);
        soon("what was seen", () -> {
            try (MomentPicture.Frame frame = new MomentPicture.Frame(app, snapshotJpeg, turn)) {
                write(spot, now, wanted, frame);
            }
        });
    }

    /**
     * The take goes on in a next file, begun at {@code timelineMs} of the take. Without this call the file is taken to begin where
     * something was last seen before it. The file has its name only a moment after the cut; what was seen in between was put down
     * for the file before, and is moved now.
     */
    public void onNextFile(@Nullable String mediaUri, long timelineMs) {
        if (mediaUri == null || mediaUri.isEmpty()) return;
        MomentRules.Spot cut = filmClock.nextFile(mediaUri, timelineMs);
        if (cut != null) soon("what was seen after the cut", () -> afterTheCut(cut, mediaUri));
    }

    public void onMotionStop(long timelineMs) {
        soon("the end of the moments", () -> end(null, 0));
    }

    /** The take has ended. */
    public void flush(long timelineMs) {
        filmClock.takeEnded();
        soon("the end of the take", () -> {
            end(null, 0);
            FilmFiles.measureSoon(app, new HashSet<>(films));
            films.clear();
        });
    }

    /** On the writer's thread. A full phone fails here and nowhere else: the recording goes on, and the next look tries again. */
    private void soon(String what, Runnable work) {
        ioExecutor.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                FLog.w(TAG, "Not written now: " + what, e);
            }
        });
    }

    /** What the settings ask for, out of what was found. */
    private List<DetectionResult> wanted(List<DetectionResult> found) {
        String scope = prefs.getDfCaptureScope();
        float person = 0f;
        for (DetectionResult d : found) if (d != null && "PERSON".equals(MomentRules.type(d.coarseType))) person = Math.max(person, d.confidence);
        List<DetectionResult> out = new ArrayList<>();
        for (DetectionResult d : found) {
            if (d == null) continue;
            String type = MomentRules.type(d.coarseType);
            if (asked(type) && MomentRules.wanted(type, d.className, d.confidence, scope, person)) out.add(d);
        }
        return out;
    }

    private boolean asked(String type) {
        switch (type) {
            case "PERSON": return prefs.isDfEventPersonEnabled();
            case "VEHICLE": return prefs.isDfEventVehicleEnabled();
            case "PET": return prefs.isDfEventPetEnabled();
            default: return prefs.isDfDangerousObjectEnabled();
        }
    }

    // ── writing it down ──

    private void write(MomentRules.Spot spot, long now, List<DetectionResult> found, MomentPicture.Frame frame) {
        String film = FilmFiles.note(db.mediaAssetDao(), spot.film, now);
        films.add(film);
        end(film, spot.ms);
        for (Following f : following) f.seenNow = false;
        for (DetectionResult d : found) {
            try {
                write(film, spot, now, d, frame);
            } catch (RuntimeException e) {          // a full phone; the others may still fit
                FLog.w(TAG, "This moment could not be written now", e);
            }
        }
    }

    private void write(String film, MomentRules.Spot spot, long now, DetectionResult d, MomentPicture.Frame frame) {
        Following f = follow(film, spot, now, d);
        f.seenNow = true;
        f.place = MomentRules.place(d.centerX, d.centerY, d.width, d.height);
        AiEventEntity m = f.moment;
        m.endMs = Math.max(m.startMs, spot.ms);
        m.lastSeenEpochMs = m.detectedAtEpochMs = now;
        m.sampleCount++;
        m.confidence = m.peakConfidence = Math.max(m.peakConfidence, d.confidence);
        m.priority = MomentRules.priority(m.peakConfidence);
        m.bboxNorm = box(f.place);
        put(m);
        picture(f, spot, now, d, frame);
    }

    private void picture(Following f, MomentRules.Spot spot, long now, DetectionResult d, MomentPicture.Frame frame) {
        long since = spot.ms - f.pictureMs;
        if (frame.none() || !MomentRules.keepPicture(f.pictures, since, true, 0)) return;       // too soon, whatever it shows
        MomentPicture p = frame.of(new MomentRules.Place(d.centerX, d.centerY, d.width, d.height), now);
        if (p == null) return;
        boolean changed = f.pictures == 0 || MomentRules.changed(f.picturePlace, f.place, d.confidence - f.pictureSure,
                MomentPicture.apart(f.pictureLook, p.look));
        if (!MomentRules.keepPicture(f.pictures, since, changed, f.still)) return;

        AiEventSnapshotEntity line = new AiEventSnapshotEntity();
        line.snapshotUid = UUID.randomUUID().toString();
        line.eventUid = f.moment.eventUid;
        line.mediaUid = f.moment.mediaUid;
        line.capturedEpochMs = now;
        line.timelineMs = spot.ms;
        line.eventType = f.moment.eventType;
        line.className = f.moment.className;
        line.confidence = d.confidence;
        line.bboxNorm = f.moment.bboxNorm;
        line.sha256 = sha256(p.jpeg);
        line.imageUri = keep(line, p.jpeg);
        if (line.imageUri == null) return;           // not saved: the next look tries again
        f.pictures++;
        f.still = changed ? 0 : f.still + 1;
        f.pictureMs = spot.ms;
        f.pictureLook = p.look;
        f.pictureSure = d.confidence;
        f.picturePlace = f.place;
        db.aiEventSnapshotDao().upsert(line);        // if this fails the picture is there, and MomentRepair lists it later
        app.sendBroadcast(new Intent(Constants.ACTION_FORENSICS_SNAPSHOT_PERSISTED)
                .putExtra("snapshot_uid", line.snapshotUid)
                .putExtra("media_uid", line.mediaUid)
                .setPackage(app.getPackageName()));
    }

    /** The moment this belongs to: the same kind of thing close to where it was, else a new one. */
    @NonNull
    private Following follow(String film, MomentRules.Spot spot, long now, DetectionResult d) {
        String type = MomentRules.type(d.coarseType), kind = MomentRules.kind(d.className);
        List<MomentRules.Place> places = new ArrayList<>();
        List<Long> since = new ArrayList<>();
        for (Following f : following) {
            boolean may = !f.seenNow && film.equals(f.moment.mediaUid) && type.equals(f.moment.eventType) && kind.equals(f.moment.className);
            places.add(may ? f.place : null);
            since.add(spot.ms - f.moment.endMs);
        }
        int same = MomentRules.sameThing(places, since, MomentRules.place(d.centerX, d.centerY, d.width, d.height));
        if (same >= 0) return following.get(same);
        Following f = new Following();
        AiEventEntity m = f.moment;
        m.eventUid = UUID.randomUUID().toString();
        m.mediaUid = film;
        m.eventType = type;
        m.className = kind;
        m.startMs = m.endMs = spot.ms;
        m.firstSeenEpochMs = now;
        m.thumbnailRef = MomentRules.instant(spot.film, spot.ms);
        m.status = "OPEN";
        m.alertState = "PENDING";
        FOLLOWED.add(m.eventUid);                    // before it is written
        following.add(f);
        return f;
    }

    /** Ends the moments out of sight at {@code ms} of {@code film} and those of other films; all of them for null. */
    private void end(@Nullable String film, long ms) {
        for (Iterator<Following> it = following.iterator(); it.hasNext(); ) {
            AiEventEntity m = it.next().moment;
            if (m.mediaUid.equals(film) && ms - m.endMs <= MomentRules.GONE_MS) continue;
            it.remove();
            m.status = "CLOSED";
            try {
                put(m);
            } catch (RuntimeException e) {          // a full phone: MomentRepair ends it later
                FLog.w(TAG, "A moment's end could not be written", e);
            }
            FOLLOWED.remove(m.eventUid);
        }
    }

    private void afterTheCut(MomentRules.Spot cut, String nextUri) {
        MediaAssetEntity was = db.mediaAssetDao().findByCurrentUri(cut.film);
        if (was == null) return;
        CutMoments cuts = new CutMoments(app, was.mediaUid, cut.ms);
        if (!cuts.any()) return;
        String next = FilmFiles.note(db.mediaAssetDao(), nextUri, System.currentTimeMillis());
        films.add(next);
        Map<String, CutMoments.Moved> moved = cuts.moveTo(next, nextUri, FOLLOWED);
        for (Following f : following) {
            CutMoments.Moved to = moved.get(f.moment.eventUid);
            if (to == null) continue;
            if (!f.moment.eventUid.equals(to.event.eventUid)) {       // it lies across the cut: its first part is written and over
                FOLLOWED.remove(f.moment.eventUid);
                f.pictures = to.pictures;
            }
            f.moment.eventUid = to.event.eventUid;
            f.moment.mediaUid = to.event.mediaUid;
            f.moment.startMs = to.event.startMs;
            f.moment.endMs = to.event.endMs;
            f.moment.firstSeenEpochMs = to.event.firstSeenEpochMs;
            f.moment.sampleCount = to.event.sampleCount;
            f.moment.thumbnailRef = to.event.thumbnailRef;
            f.pictureMs -= cut.ms;
        }
    }

    private void put(AiEventEntity m) {
        if (db.aiEventDao().insertIgnore(m) == -1L) db.aiEventDao().update(m);
    }

    private static String box(MomentRules.Place p) { return p.x + "," + p.y + "," + p.w + "," + p.h; }

    /**
     * Saves the picture under Detect's folder, by day and film; its name says its moment, time and own id, so that it can be
     * listed again from the name alone. A full phone or a kill never leaves half a picture. Null when it could not be saved.
     */
    @Nullable
    private String keep(AiEventSnapshotEntity line, byte[] jpeg) {
        File ext = app.getExternalFilesDir(null);
        if (ext == null) return null;
        File dir = new File(ext, "FadCam/Forensics/Snapshots/"
                + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(line.capturedEpochMs)) + "/" + line.mediaUid);
        File out = new File(dir, MomentRules.PictureName.of(line.eventUid, line.timelineMs, line.snapshotUid));
        File part = new File(dir, out.getName() + MomentRepair.PART);
        boolean whole = false;
        if (dir.isDirectory() || dir.mkdirs()) {
            try (FileOutputStream o = new FileOutputStream(part)) {
                o.write(jpeg);
                o.getFD().sync();
                whole = true;
            } catch (IOException e) {
                FLog.w(TAG, "A picture could not be saved", e);
            }
        }
        if (whole && part.renameTo(out)) return Uri.fromFile(out).toString();
        part.delete();
        return null;
    }

    static String sha256(byte[] data) {
        try {
            StringBuilder b = new StringBuilder(64);
            for (byte x : MessageDigest.getInstance("SHA-256").digest(data)) {
                b.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            }
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);      // every Android has it
        }
    }
}
