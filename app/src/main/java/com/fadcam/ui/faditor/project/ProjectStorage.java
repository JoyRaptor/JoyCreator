package com.fadcam.ui.faditor.project;

import com.fadcam.ui.faditor.motion.MotionShutter;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.StyleSpan;
import com.fadcam.ui.faditor.model.Timeline;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

import java.io.File;
import java.io.FileReader;
import java.io.FilenameFilter;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Handles JSON persistence for Faditor projects.
 *
 * <p>Projects are stored in app-internal storage at:
 * {@code files/faditor/projects/{projectId}/project.json}</p>
 *
 * <p>Uses Gson for serialization with custom adapters for {@link Uri},
 * {@link Clip}, and {@link FaditorProject} types.</p>
 */
public class ProjectStorage {

    private static final String TAG = "ProjectStorage";
    public static final String PROJECTS_DIR = "faditor/projects";
    public static final String PROJECT_FILE = "project.json";

    @NonNull
    private final File projectsRoot;

    @NonNull
    private final Gson gson;
    private final Gson compactGson;
    
    @NonNull
    private final Context context;

    // Serial executor for disk writes. The JSON is serialized on the caller's
    // thread (so it reads a consistent project snapshot with no concurrent-
    // modification risk), but the file I/O — the slow, variable-latency part —
    // runs here off the main thread. Serial ordering guarantees the newest save
    // wins and never interleaves with an older one.
    @NonNull
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    @Nullable
    private volatile Future<?> lastWrite;

    // ── One writer at a time, and a memory of what this storage last saw on disk ──
    //
    // Work-loss audit 2026-11-10. Three things went wrong without these:
    //  1. A synchronous save (main thread) and a queued one (the writer thread) could run
    //     writeProjectJson at the same moment on the SAME project.json.tmp: two streams into one
    //     file, then two rotations. The result could be an unreadable project.json and no .bak.
    //  2. A queued save that a later synchronous save overtook (the 3 s flush ran out) landed
    //     afterwards and put the older project back.
    //  3. Whoever saved last won, silently: an editor left in the back stack wrote its old copy
    //     over newer work the moment it was closed. Nothing kept what it replaced.

    /** One lock per project folder, shared by every ProjectStorage in the process. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> WRITE_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** Every save gets the next number, taken on the caller's thread: the order the saves were ASKED for. */
    private static final java.util.concurrent.atomic.AtomicLong SAVE_SEQ =
            new java.util.concurrent.atomic.AtomicLong();
    /** Per project: the newest save number this storage has written. A queued older one is dropped. */
    private final java.util.concurrent.ConcurrentHashMap<String, Long> newestWritten =
            new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * Per project: what project.json looked like when THIS storage last read or wrote it
     * ({@link DiskStamp#of}). A different file now means someone else wrote it since.
     */
    private final java.util.concurrent.ConcurrentHashMap<String, long[]> seenOnDisk =
            new java.util.concurrent.ConcurrentHashMap<>();

    @NonNull
    private static Object writeLock(@NonNull File projectDir) {
        String key = projectDir.getAbsolutePath();
        Object lock = WRITE_LOCKS.get(key);
        if (lock != null) return lock;
        Object fresh = new Object();
        Object raced = WRITE_LOCKS.putIfAbsent(key, fresh);
        return raced != null ? raced : fresh;
    }

    /**
     * True when project.json has been written by someone else since this storage last loaded or
     * saved that project: another editor on the same project, Joybot, Sprite Lab, a board sent
     * from Joy Brush. The copy in memory is then older than the file, and saving it would undo
     * their work. False when this storage has never loaded or saved the project.
     */
    public boolean changedOutside(@NonNull String projectId) {
        long[] seen = seenOnDisk.get(projectId);
        if (seen == null) return false;
        File projectDir = getProjectDir(projectId);
        synchronized (writeLock(projectDir)) {
            return DiskStamp.differs(seen, new File(projectDir, PROJECT_FILE));
        }
    }

    /**
     * Create a ProjectStorage instance.
     *
     * @param context application or activity context
     */
    public ProjectStorage(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.projectsRoot = new File(context.getFilesDir(), PROJECTS_DIR);
        if (!projectsRoot.exists()) {
            projectsRoot.mkdirs();
        }
        this.gson = createGson();
        this.compactGson = gsonBuilder().create();
    }

    // ── Public API ───────────────────────────────────────────────────

    /**
     * Save a project to disk. Creates or overwrites the project file.
     *
     * @param project the project to save
     * @return true if successful, false otherwise
     */
    public boolean save(@NonNull FaditorProject project) {
        // Downgrade guard (PLAN §4.1(2)): never overwrite a project written by a newer
        // build — doing so would silently drop the data we couldn't parse. Refuse & log.
        if (project.isLoadedFromNewerVersion()) {
            FLog.w(TAG, "save() refused: project '" + project.getName()
                    + "' was made with a newer version and is read-only.");
            return false;
        }
        // Concurrent-instance guard (Stage 1 P0 fix) — see FaditorProject#diskLastModifiedAtLastSync.
        mergeTrackFlagsIfStale(project);
        // Stage 1 P0 fix: every call site only ever calls save()/saveAsync() right after
        // a real edit (the existing convention throughout this codebase), but most edits
        // — including every M6 track-flags toggle — mutate Timeline directly and never
        // call FaditorProject#touch(). Without this, lastModified stays frozen at
        // load/creation time for the whole session, which breaks the freshness signal
        // mergeTrackFlagsIfStale (and the "recent projects" sort) depend on. Bumping it
        // here, once, right before every write, guarantees it always reflects "the
        // moment this save happened" regardless of what the caller touched.
        project.touch();
        final long seq = SAVE_SEQ.incrementAndGet();
        String json = jsonForSave(project);
        boolean ok = writeProjectJson(project.getId(), json, seq, false);
        if (ok) project.setDiskLastModifiedAtLastSync(project.getLastModified());
        return ok;
    }

    /**
     * Like {@link #save} but only the JSON serialization runs on the caller's
     * thread; the file write is queued on a background serial executor. Use this
     * on the hot per-edit path so trimming/importing/transitions don't block the
     * UI thread on disk I/O. Forced/critical saves (onPause/onDestroy) should use
     * the synchronous {@link #save} (optionally after {@link #flushPendingWrites}).
     */
    public void saveAsync(@NonNull FaditorProject project) {
        // Downgrade guard (PLAN §4.1(2)) — see save().
        if (project.isLoadedFromNewerVersion()) {
            FLog.w(TAG, "saveAsync() refused: project '" + project.getName()
                    + "' was made with a newer version and is read-only.");
            return;
        }
        // Concurrent-instance guard (Stage 1 P0 fix) — see FaditorProject#diskLastModifiedAtLastSync.
        // Checked/merged on the CALLER thread (cheap — peeks one field, and only reads
        // the rest of the file when that field actually indicates staleness) so a
        // stale instance's queued write already carries the merged flags.
        mergeTrackFlagsIfStale(project);
        project.touch(); // Stage 1 P0 fix — see the comment in save() above.
        final String id = project.getId();
        final long syncedLastModified = project.getLastModified();
        final long seq = SAVE_SEQ.incrementAndGet();
        // The project is read on the caller's thread (no CME); making the text of what was read is not its business.
        final JsonObject read = treeForSave(project);
        lastWrite = ioExecutor.submit(() -> {
            String json = gson.toJson(read);
            // Queued: dropped if a later save from this storage has already been written.
            if (writeProjectJson(id, json, seq, true)) {
                project.setDiskLastModifiedAtLastSync(syncedLastModified);
            }
        });
    }

    /**
     * Concurrent-instance guard (Stage 1 P0 fix: "shows unlocked, acts locked").
     *
     * <p>{@code FaditorEditorActivity} has no {@code launchMode} restriction, so two
     * instances can hold separate in-memory copies of the SAME project id (e.g. the
     * same recent project opened twice from different entry points, one left
     * backgrounded — {@code onPause()} unconditionally saves). Each edits its own
     * copy; whichever instance's save runs LAST would normally win the file
     * unconditionally — including a stale copy from BEFORE the other instance's
     * edits, silently reverting them. This is how a lock/unlock toggle done in one
     * instance could be undone by another, days-old, backgrounded instance finally
     * pausing/finishing (the user sees the icon they just set, but the file — and
     * the next reload — reflects the older instance's flags).</p>
     *
     * <p>Rather than refuse the save outright (which would leave a legitimately-
     * still-in-use "stale" instance permanently unable to save with no recovery),
     * this merges forward JUST the {@code trackFlags} side-table — the exact data
     * class that desyncs — from the fresher on-disk copy into {@code project}'s
     * {@link Timeline} before serializing. Every other field in {@code project}
     * (clips, overlays, audio, the user's actual in-progress edit) is untouched.</p>
     *
     * <p><b>Per-track, baseline-aware merge</b> (see {@link
     * Timeline#trackFlagsChangedSinceLoad}): for each track id that appears in
     * EITHER this instance's current flags or the fresher on-disk copy's flags,
     * take {@code theirs} (disk) UNLESS this instance's flags for that exact id
     * have changed since ITS OWN load — i.e. this instance genuinely edited that
     * track this session, in which case this instance's value wins (a same-track
     * conflict — both instances touched the identical id — still resolves to
     * whichever save physically lands last, same as today's baseline). Every track
     * NEITHER instance touched, or only the OTHER instance touched, correctly picks
     * up the fresher copy's value — including a revert to default (an id present
     * in {@code mine} but absent from {@code theirs} is cleared, not just left
     * alone), which an earlier gap-fill-only version of this guard got wrong: it
     * could not tell "the other instance reverted this to default" apart from
     * "this instance's own brand-new edit hasn't reached disk yet" just from map
     * presence, and ended up discarding a same-session edit made moments earlier
     * on an UNRELATED track id purely because that id happened to already have an
     * incidental entry. Comparing against the per-Timeline load-time baseline
     * removes that ambiguity without needing a full vector-clock.</p>
     */
    private void mergeTrackFlagsIfStale(@NonNull FaditorProject project) {
        long syncedAt = project.getDiskLastModifiedAtLastSync();
        if (syncedAt < 0) return; // never synced yet (new project) — nothing to merge against
        Long diskLastModified = peekDiskLastModified(project.getId());
        if (diskLastModified == null || diskLastModified <= syncedAt) return; // not stale
        // Straight from the file, and without remembering it: a peek here must not make a file
        // somebody else wrote look like one this storage has already seen (changedOutside).
        FaditorProject onDisk = loadFromDisk(project.getId(), false);
        if (onDisk == null) return; // inconclusive — leave project untouched
        Timeline mine = project.getTimeline();
        Timeline theirs = onDisk.getTimeline();
        java.util.Set<String> allIds = new java.util.LinkedHashSet<>();
        allIds.addAll(mine.getAllTrackFlags().keySet());
        allIds.addAll(theirs.getAllTrackFlags().keySet());
        int merged = 0;
        for (String trackId : allIds) {
            if (mine.trackFlagsChangedSinceLoad(trackId)) continue; // this session's own edit wins
            com.fadcam.ui.faditor.layers.TrackFlags theirValue = theirs.getAllTrackFlags().get(trackId);
            mine.setTrackFlags(trackId, theirValue != null ? theirValue.copy() : null);
            merged++;
        }
        if (merged > 0) {
            FLog.w(TAG, "mergeTrackFlagsIfStale: project '" + project.getName()
                    + "' has a newer copy on disk (saved by another instance) — pulled forward "
                    + merged + " track-flag entry/entries this instance hadn't itself edited.");
        }
    }

    /**
     * Cheaply read just the {@code lastModified} field from the current on-disk
     * project.json, without deserializing the whole project. Returns {@code null}
     * if the file doesn't exist or can't be parsed (treated as "not stale" by the
     * caller — this guard only ever acts on POSITIVE evidence of a newer file,
     * never on an inconclusive read, so it can't touch data on an ambiguous read).
     */
    @Nullable
    private Long peekDiskLastModified(@NonNull String projectId) {
        File file = new File(getProjectDir(projectId), PROJECT_FILE);
        if (!file.exists()) return null;
        // Only as far as the field, which is written before the clips: every save asks this, and a full film is megabytes.
        try (com.google.gson.stream.JsonReader reader = new com.google.gson.stream.JsonReader(
                new java.io.BufferedReader(new FileReader(file)))) {
            reader.beginObject();
            while (reader.hasNext()) {
                if ("lastModified".equals(reader.nextName())
                        && reader.peek() != com.google.gson.stream.JsonToken.NULL) return reader.nextLong();
                reader.skipValue();
            }
        } catch (Exception e) {
            FLog.w(TAG, "peekDiskLastModified: failed to read " + projectId, e);
        }
        return null;
    }

    /** Only the disk writer can attest that an empty edit was explicitly saved. */
    private String jsonForSave(FaditorProject project) {
        return gson.toJson(treeForSave(project));
    }

    private JsonObject treeForSave(FaditorProject project) {
        JsonObject json = gson.toJsonTree(project).getAsJsonObject();
        if (!hasAnyContent(project) && !project.hasLoadSkips()) json.addProperty("savedEmptyTimeline", true);
        return json;
    }

    /** Block (briefly) until queued async writes have flushed — call before the activity dies. */
    public void flushPendingWrites() {
        Future<?> f = lastWrite;
        if (f == null) return;
        try {
            f.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            FLog.w(TAG, "flushPendingWrites: timed out or failed", e);
        }
    }

    /** A write that is not one of a run of saves (a load-time migration): never dropped as older. */
    private boolean writeProjectJson(@NonNull String projectId, @NonNull String json) {
        return writeProjectJson(projectId, json, SAVE_SEQ.incrementAndGet(), false);
    }

    /**
     * Atomic write of a pre-serialized project JSON string. Safe to run off the main thread.
     * One at a time per project, across every ProjectStorage in the process.
     *
     * @param seq      the save's number (see {@link #SAVE_SEQ})
     * @param droppable a queued save: skipped (false is returned) when this storage has already
     *                  written a later one, so it cannot put an older project back
     */
    private boolean writeProjectJson(@NonNull String projectId, @NonNull String json,
                                     long seq, boolean droppable) {
        File projectDir = getProjectDir(projectId);
        synchronized (writeLock(projectDir)) {
            Long newest = newestWritten.get(projectId);
            if (droppable && newest != null && newest > seq) {
                FLog.d(TAG, "Dropped a queued save that a later one overtook: " + projectId);
                return false;
            }
            boolean ok = writeProjectJsonLocked(projectId, projectDir, json);
            if (ok) {
                if (newest == null || newest < seq) newestWritten.put(projectId, seq);
                seenOnDisk.put(projectId, DiskStamp.of(new File(projectDir, PROJECT_FILE)));
            }
            return ok;
        }
    }

    /** How many replaced or unreadable copies each project keeps (a safety net, not an archive). */
    private static final int KEPT_COPIES = 5;

    private boolean writeProjectJsonLocked(@NonNull String projectId, @NonNull File projectDir,
                                           @NonNull String json) {
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            FLog.e(TAG, "Failed to create project directory: " + projectDir);
            return false;
        }

        // Atomic-ish save: write to a temp file, then rotate the previous good
        // copy to .bak and move temp into place. A crash mid-write can no longer
        // corrupt project.json (which previously wiped a user's project).
        File file = new File(projectDir, PROJECT_FILE);
        File tmp = new File(projectDir, PROJECT_FILE + ".tmp");
        File bak = new File(projectDir, PROJECT_FILE + ".bak");

        if (tmp.isFile() && readableGeneration(tmp, projectId)
                && !readableGeneration(file, projectId) && !readableGeneration(bak, projectId)) {
            // A previous process stopped before publication. Do not truncate its only usable
            // generation when opening the staging stream below.
            if (bak.exists()) {
                keepUnreadable(projectDir, bak);
                if (!bak.delete()) return false;
            }
            if (!tmp.renameTo(bak)) return false;
        }

        // sync() before the rename: without it a power cut or hard reboot can leave the renamed
        // file empty, because the rename reaches the disk before the bytes do.
        java.security.MessageDigest stagedDigest = newDigest();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
             java.io.Writer writer = new java.io.OutputStreamWriter(
                     new java.security.DigestOutputStream(out, stagedDigest), java.nio.charset.StandardCharsets.UTF_8)) {
            writer.write(json);
            writer.flush();
            out.getFD().sync();
        } catch (IOException e) {
            FLog.e(TAG, "Failed to write temp project: " + projectId, e);
            tmp.delete();
            return false;
        }

        // The file is not the one this storage last read or wrote: somebody else saved this
        // project since (another editor on it, Joybot, Sprite Lab, a board from Joy Brush), and
        // this save is about to replace their work with a copy that never saw it. The save still
        // happens (the caller decided it should), but what it replaces is kept, so it can be
        // brought back. The .bak alone is not enough: the very next save rotates it away.
        long[] seen = seenOnDisk.get(projectId);
        if (seen != null && file.isFile() && DiskStamp.differs(seen, file)) {
            File kept = DiskStamp.keepCopy(projectDir, file, DiskStamp.REPLACED_PREFIX, KEPT_COPIES);
            FLog.w(TAG, "Saving over a project.json somebody else wrote since this copy was loaded: "
                    + projectId + (kept != null ? "; what it replaces is kept as backups/" + kept.getName()
                    : "; could not keep a copy of what it replaces"));
        }

        // Rotate only a readable generation. A recovery save can be replacing corrupt bytes
        // while .bak still holds the project we just opened.
        if (file.exists()) {
            if (matchesLastPublication(file, projectId) || readableGeneration(file, projectId)) {
                if (bak.exists() && !bak.delete()) return false;
                if (!file.renameTo(bak)) return false;
            } else {
                keepUnreadable(projectDir, file);
                if (!file.delete()) return false;
            }
        }
        // Leave both the backup and the synced stage available on a failed rename.
        if (!tmp.renameTo(file)) {
            FLog.e(TAG, "Failed to publish staged project: " + projectId);
            return false;
        }
        publishedDigests.put(projectId, stagedDigest.digest());
        // Keep the copy in the user's Joy Creator folder current (a few seconds later, off this thread).
        com.fadcam.joyfolder.studio.StudioMirror.onProjectSaved(context, projectId);
        return true;
    }

    /**
     * Load a project from disk by ID.
     *
     * @param projectId the project ID
     * @return the loaded project, or null if not found or corrupt
     */
    @Nullable
    public FaditorProject load(@NonNull String projectId) {
        return loadFromDisk(projectId, true);
    }

    /**
     * Whether a parsed project holds anything a person made. Video clips are only one kind of
     * content: an audio-only project (a podcast), a title-only one, a sprite or avatar library are
     * all real. The old test here was video clips, sprite sheets or avatar rigs, so an audio-only
     * project.json was read as "empty/invalid" on EVERY open and the project came back from its
     * .bak instead: one save behind, silently (work-loss audit 2026-11-10).
     */
    static boolean hasAnyContent(@Nullable FaditorProject p) {
        if (p == null || p.getTimeline() == null) return false;
        Timeline t = p.getTimeline();
        return !t.isEmpty()
                || !t.getOverlayClips().isEmpty()
                || !t.getAdjustmentLayers().isEmpty()
                || t.hasWaveformOverlays()
                || t.hasAudioClips()
                || !t.getTextOverlays().isEmpty()
                || !t.getSpriteOverlays().isEmpty()
                || !p.getSpriteSheets().isEmpty()
                || !p.getAvatarRigs().isEmpty();
    }

    /**
     * A project is the folder it lives in. The id INSIDE a project file decides where every later
     * save goes, so a file carrying another project's id is a file that will save over that other
     * project (work-loss audit 2026-11-11). It happens: a project brought in from a zip keeps the
     * original's undo history and backup, each snapshot stamped with the original's id; one Undo in
     * the copy, and the copy saved itself into the original's folder from then on.
     *
     * @return {@code p} when it already carries {@code projectId}; otherwise the same content
     *         re-read as project {@code projectId}; null when that re-read fails
     */
    @Nullable
    private FaditorProject asProject(@NonNull String projectId, @Nullable FaditorProject p,
                                     @NonNull String json) {
        if (p == null || projectId.equals(p.getId())) return p;
        FLog.w(TAG, "Project data for " + projectId + " carried the id of another project ("
                + p.getId() + "); reading it as " + projectId);
        try {
            JsonObject root = gson.fromJson(json, JsonObject.class);
            if (root == null) return null;
            root.addProperty("id", projectId);
            FaditorProject fixed = gson.fromJson(root, FaditorProject.class);
            return fixed != null && projectId.equals(fixed.getId()) ? fixed : null;
        } catch (Exception e) {
            FLog.e(TAG, "Could not re-read project data as " + projectId, e);
            return null;
        }
    }

    @NonNull
    private static String readWhole(@NonNull File file) throws IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    /**
     * {@link #fromJson(String)} for a snapshot that must come back as a given project (undo and
     * redo): see {@link #asProject}.
     */
    @Nullable
    public FaditorProject fromJson(@NonNull String json, @NonNull String projectId) {
        FaditorProject p = fromJson(json);
        if (p == null || projectId.equals(p.getId())) return p;
        try {
            JsonObject root = gson.fromJson(json, JsonObject.class);
            if (root == null) return null;
            root.addProperty("id", projectId);
            FLog.w(TAG, "A snapshot carried the id of another project (" + p.getId()
                    + "); restoring it as " + projectId);
            return fromJson(gson.toJson(root));
        } catch (Exception e) {
            FLog.e(TAG, "Could not restore a snapshot as " + projectId, e);
            return null;
        }
    }

    /**
     * @param remember true for a load whose result someone will hold and later save: this storage
     *                 then remembers what the file looked like, so a later save can tell that
     *                 somebody else wrote the file in between ({@link #changedOutside}). False for
     *                 a peek that is thrown away (the stale-flags merge), which must not make a
     *                 file written by someone else look like one this storage has seen.
     */
    @Nullable
    private FaditorProject loadFromDisk(@NonNull String projectId, boolean remember) {
        File projectDir = getProjectDir(projectId);
        File file = new File(projectDir, PROJECT_FILE);
        File bak = new File(projectDir, PROJECT_FILE + ".bak");

        // Files this project uses inside the user's Joy Creator folder may have been moved or
        // renamed there; point the project at where they are now before reading it.
        com.fadcam.joyfolder.studio.StudioMirror.healMovedFiles(context, projectId, file);

        // Open under the write lock, read outside it. A save swaps the file in with two renames
        // (project.json to .bak, then the new one into place); a reader arriving between them
        // found no project.json and fell back to the .bak, an older project. Once open, the
        // stream belongs to the file it opened, whatever is renamed afterwards.
        FileReader mainReader = null;
        long[] stamp;
        synchronized (writeLock(projectDir)) {
            finishStoppedSave(projectDir, projectId);
            stamp = DiskStamp.of(file);
            if (file.exists()) {
                try {
                    mainReader = new FileReader(file);
                } catch (IOException e) {
                    FLog.e(TAG, "Main project file could not be opened: " + projectId, e);
                }
            }
        }

        FaditorProject emptyMain = null;
        if (mainReader != null) {
            try (FileReader reader = mainReader) {
                JsonObject data = gson.fromJson(reader, JsonObject.class);
                FaditorProject p = gson.fromJson(data, FaditorProject.class);
                if (p != null && !projectId.equals(p.getId())) p = asProject(projectId, p, data.toString());
                boolean savedEmpty = p != null && !p.hasLoadSkips()
                        && data.has("savedEmptyTimeline") && data.get("savedEmptyTimeline").isJsonPrimitive()
                        && data.get("savedEmptyTimeline").getAsJsonPrimitive().isBoolean()
                        && data.get("savedEmptyTimeline").getAsBoolean()
                        && data.has("timeline") && data.get("timeline").isJsonObject()
                        && data.getAsJsonObject("timeline").has("clips")
                        && data.getAsJsonObject("timeline").get("clips").isJsonArray()
                        && data.getAsJsonObject("timeline").getAsJsonArray("clips").size() == 0;
                if (hasAnyContent(p) || savedEmpty) {
                    // Concurrent-instance guard (Stage 1 P0 fix): this copy is now known
                    // to match the file exactly — record its lastModified as the sync
                    // point so a LATER save from this same in-memory copy can detect if
                    // some OTHER instance has since saved something newer.
                    p.setDiskLastModifiedAtLastSync(p.getLastModified());
                    if (remember) seenOnDisk.put(projectId, stamp);
                    // One-time transcript-duplicate migration (backup-first; see method doc).
                    dedupTranscriptsWithBackup(p, file);
                    // Then collapse per-clip forks onto one shared transcript per id, so an
                    // edit made from any clip is an edit everywhere (backup-first too).
                    shareTranscriptsWithBackup(p, file);
                    healDanglingAnchors(p);
                    return p;
                }
                if (p != null && p.getTimeline() != null) emptyMain = p;
                FLog.w(TAG, "Main project file empty/invalid, trying backup: " + projectId);
            } catch (Exception e) {
                FLog.e(TAG, "Main project file corrupt, trying backup: " + projectId, e);
                // The next save rotates this file to .bak and the one after that deletes it. It may
                // still hold most of the project (a cut-off file does), so keep it where it can be
                // looked at. Once per distinct file: a list refresh loads again and again.
                keepUnreadable(projectDir, file);
            }
        }

        // Fall back to the last good backup if the main file is missing/corrupt.
        if (bak.exists()) {
            try (FileReader reader = new FileReader(bak)) {
                FaditorProject p = gson.fromJson(reader, FaditorProject.class);
                if (p != null && !projectId.equals(p.getId())) p = asProject(projectId, p, readWhole(bak));
                // A main file that opened but holds nothing is still newer than its backup. Prefer
                // the backup only when the backup has something the main file does not.
                if (p != null && (emptyMain == null || hasAnyContent(p))) {
                    FLog.i(TAG, "Recovered project from backup: " + projectId);
                    p.setOpenedFromOlderSave(true);   // the editor tells the person
                    // Same sync-point bookkeeping as the main-file path above.
                    p.setDiskLastModifiedAtLastSync(p.getLastModified());
                    if (remember) seenOnDisk.put(projectId, stamp);
                    // Same duplicate migration as the main-file path (backs up the
                    // .bak we actually loaded from).
                    dedupTranscriptsWithBackup(p, bak);
                    healDanglingAnchors(p);
                    return p;
                }
            } catch (Exception e) {
                FLog.e(TAG, "Backup project also corrupt: " + projectId, e);
            }
        }

        if (emptyMain == null) {
            // The stable files take precedence over an uncommitted newer edit. This path is
            // reserved for the interruption that left neither stable file usable.
            File stage = new File(projectDir, PROJECT_FILE + ".tmp");
            synchronized (writeLock(projectDir)) {
                if (readableGeneration(stage, projectId)) {
                    try (FileReader reader = new FileReader(stage)) {
                        FaditorProject p = gson.fromJson(reader, FaditorProject.class);
                        p.setDiskLastModifiedAtLastSync(p.getLastModified());
                        if (remember) seenOnDisk.put(projectId, stamp);
                        healDanglingAnchors(p);
                        return p;
                    } catch (Exception e) {
                        FLog.w(TAG, "Could not open interrupted save", e);
                    }
                }
            }
        }

        // Nothing better than a main file that opened but holds nothing yet (a blank project saved
        // before anything was added): that is still the project.
        if (emptyMain != null) {
            emptyMain.setDiskLastModifiedAtLastSync(emptyMain.getLastModified());
            if (remember) seenOnDisk.put(projectId, stamp);
            healDanglingAnchors(emptyMain);
            return emptyMain;
        }

        FLog.d(TAG, "No loadable project found: " + projectId);
        return null;
    }

    private final java.util.concurrent.ConcurrentHashMap<String, byte[]> publishedDigests =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static java.security.MessageDigest newDigest() {
        try { return java.security.MessageDigest.getInstance("SHA-256"); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private boolean matchesLastPublication(File file, String id) {
        byte[] expected = publishedDigests.get(id);
        if (expected == null) return false;
        java.security.MessageDigest digest = newDigest();
        try (java.io.InputStream input = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[16384];
            int n;
            while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
            return java.security.MessageDigest.isEqual(expected, digest.digest());
        } catch (IOException e) { return false; }
    }

    private boolean readableGeneration(File f, String projectId) {
        if (!f.isFile()) return false;
        try (FileReader reader = new FileReader(f)) {
            JsonObject data = gson.fromJson(reader, JsonObject.class);
            if (data == null || !hasValue(data, "id") || !projectId.equals(data.get("id").getAsString())
                    || !data.has("timeline") || !data.get("timeline").isJsonObject()) return false;
            return gson.fromJson(data, FaditorProject.class) != null;
        } catch (Exception invalid) {
            return false;
        }
    }

    /**
     * The app was stopped between the two renames of a save: project.json has become the backup and the newest save
     * still lies in project.json.tmp, whole (it is synced before the first rename). Finish that save, or the project
     * would open one save behind. Call under the write lock.
     */
    private void finishStoppedSave(@NonNull File projectDir, @NonNull String projectId) {
        File file = new File(projectDir, PROJECT_FILE);
        File stage = new File(projectDir, PROJECT_FILE + ".tmp");
        if (file.exists() || !readableGeneration(stage, projectId)) return;
        if (stage.renameTo(file)) FLog.i(TAG, "Finished a save that was stopped half way: " + projectId);
    }

    private static void keepUnreadable(@NonNull File projectDir, @NonNull File file) {
        try {
            for (File kept : DiskStamp.kept(projectDir, DiskStamp.UNREADABLE_PREFIX)) {
                if (kept.length() == file.length()) return;   // this one is already kept
            }
            File copy = DiskStamp.keepCopy(projectDir, file, DiskStamp.UNREADABLE_PREFIX, 3);
            if (copy != null) FLog.w(TAG, "Kept the unreadable project file as backups/" + copy.getName());
        } catch (Exception e) {
            FLog.w(TAG, "Could not keep the unreadable project file", e);
        }
    }

    /**
     * Whether a {@code project.json.bak} exists for this project — i.e. whether the
     * "open the last backup instead" choice can be offered when {@link #load} reports
     * skipped items (load-failure SHAPE fix).
     */
    public boolean hasBackup(@NonNull String projectId) {
        return new File(getProjectDir(projectId), PROJECT_FILE + ".bak").exists();
    }

    /**
     * Load ONLY the {@code project.json.bak} backup, ignoring the (possibly
     * partly-malformed) main file. Used when the user, told that {@link #load} had to
     * skip some items, explicitly chooses "open the last backup instead". Returns
     * {@code null} if there is no readable backup. The same per-item tolerance and
     * transcript migrations that {@link #load} applies to the main file apply here, so
     * the backup itself is served as-good-as-possible rather than all-or-nothing.
     */
    @Nullable
    /**
     * Re-home rider anchors that point at clips this project does not contain — the same shape as
     * {@code pruneOrphanedTrackFlags}, for {@code hostClipId}. See
     * {@link com.fadcam.ui.faditor.model.Timeline#healDanglingHostAnchors()} for why a dangling
     * anchor is not cosmetic: such a rider is read as an orphan and therefore never ripples again.
     *
     * <p>Called from the LOAD paths only, deliberately NOT from the shared deserializer, which also
     * runs on every undo/redo snapshot restore. A restore is not the moment to repair anything: the
     * state being restored is the truth, and an orphan that is still awaiting §4A's re-anchor-or-
     * delete answer would have that question silently answered for it.</p>
     */
    private void healDanglingAnchors(@NonNull FaditorProject p) {
        if (p.getTimeline() == null) return;
        p.getTimeline().resolveSpaceLinks();   // followers find their parents (LINKING)
        List<String> healed = p.getTimeline().healDanglingHostAnchors();
        if (!healed.isEmpty()) {
            FLog.w(TAG, "Re-homed " + healed.size()
                    + " dangling host anchor(s) on load: " + healed);
        }
    }

    public FaditorProject loadBackupOnly(@NonNull String projectId) {
        File bak = new File(getProjectDir(projectId), PROJECT_FILE + ".bak");
        if (!bak.exists()) {
            FLog.w(TAG, "loadBackupOnly: no backup for " + projectId);
            return null;
        }
        try (FileReader reader = new FileReader(bak)) {
            FaditorProject p = gson.fromJson(reader, FaditorProject.class);
            if (p != null && !projectId.equals(p.getId())) p = asProject(projectId, p, readWhole(bak));
            if (p != null && p.getTimeline() != null) {
                p.setDiskLastModifiedAtLastSync(p.getLastModified());
                // The person chose the backup over the main file: saving over that main file later
                // is their decision, not somebody else's write to protect (changedOutside).
                seenOnDisk.put(projectId, DiskStamp.of(new File(getProjectDir(projectId), PROJECT_FILE)));
                dedupTranscriptsWithBackup(p, bak);
                shareTranscriptsWithBackup(p, bak);
                healDanglingAnchors(p);
                FLog.i(TAG, "loadBackupOnly: opened backup for " + projectId
                        + " (skips=" + p.getLoadSkips().size() + ")");
                return p;
            }
        } catch (Exception e) {
            FLog.e(TAG, "loadBackupOnly: backup unreadable for " + projectId, e);
        }
        return null;
    }

    /**
     * One-time (idempotent) migration: strip accumulated duplicate transcript
     * versions from a freshly loaded project — see {@link
     * com.fadcam.ui.faditor.transcript.TranscriptDedup} for the exact keep/remove
     * rule (live version untouched by identity, user-edited versions never
     * removed).
     *
     * <p><b>Backup-first, verified:</b> nothing is mutated until a timestamped
     * byte-copy of the exact file we loaded from exists under
     * {@code <projectDir>/backups/project-yyyyMMdd-HHmmss.json} and is non-empty
     * and size-identical to the source. If the backup can't be verified the
     * project is returned exactly as parsed (no dedup).</p>
     *
     * <p><b>Undo safety:</b> this runs inside {@link #load} — before the editor
     * creates its UndoManager or loads undo history, so no in-session snapshot
     * can predate it. Persisted undo snapshots from OLD sessions may still
     * contain the duplicates, but every snapshot restore goes through
     * {@link #fromJson}, which applies the same (memory-only) dedup — so an
     * undo can never resurrect the duplicates.</p>
     *
     * <p>After a verified backup the deduped JSON is written straight back via
     * {@link #writeProjectJson} — deliberately NOT {@link #save}: no
     * {@code touch()} (lastModified stays as loaded, so the recent-projects
     * order and the concurrent-instance staleness signal are unaffected) and no
     * re-entrant merge machinery. Downgrade guard respected: projects written
     * by a newer app version are never touched.</p>
     */
    /**
     * One-time (idempotent) migration: collapse per-clip transcript FORKS onto one shared
     * instance per id, reconstructing legacy partitions on the way — see {@link
     * com.fadcam.ui.faditor.transcript.TranscriptSharing} for the merge rule and the two
     * fork shapes it has to tell apart.
     *
     * <p>Backup-first and verified, exactly like {@link #dedupTranscriptsWithBackup}:
     * nothing is mutated until a byte-copy of the file we loaded exists and is
     * size-identical. This one earns that caution — an earlier first-wins version of this
     * migration would have replaced a 1112-word transcript with a 1110-word one on the
     * reporter's live project.</p>
     */
    private void shareTranscriptsWithBackup(@NonNull FaditorProject p, @NonNull File sourceFile) {
        try {
            if (p.isLoadedFromNewerVersion()) return;
            if (com.fadcam.ui.faditor.transcript.TranscriptSharing.countForks(p) <= 0) return;

            // Sharing is an IN-MEMORY collapse, and each clip still serialises its own copy
            // (the file-level dedup is a schema change, deliberately deferred). So forks
            // reappear on every load and this runs every time. Only the RECONSTRUCTION of
            // legacy partitions actually changes the data and is worth a backup + rewrite;
            // a pure re-collapse must not, or opening a project would write a fresh
            // multi-megabyte backup each time. Measured: two 5.3MB backups from a single app
            // launch before this check existed.
            com.fadcam.ui.faditor.transcript.TranscriptSharing.Result dry =
                    com.fadcam.ui.faditor.transcript.TranscriptSharing.shareProject(p);
            if (dry.recovered <= 0) {
                FLog.d(TAG, "transcriptSharing: " + dry + " (in-memory only, nothing to persist)");
                return;
            }

            File backupsDir = new File(sourceFile.getParentFile(), "backups");
            if (!backupsDir.exists() && !backupsDir.mkdirs()) {
                FLog.w(TAG, "transcriptSharing: cannot create backups dir — skipping");
                return;
            }
            String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(new java.util.Date());
            File backup = new File(backupsDir, "project-preshare-" + ts + ".json");
            try (java.io.FileInputStream in = new java.io.FileInputStream(sourceFile);
                 java.io.FileOutputStream out = new java.io.FileOutputStream(backup)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                out.getFD().sync();
            }
            if (!backup.exists() || backup.length() <= 0
                    || backup.length() != sourceFile.length()) {
                FLog.w(TAG, "transcriptSharing: backup verification FAILED — skipping");
                backup.delete();
                return;
            }

            // Already applied above (idempotent); persist that result.
            com.fadcam.ui.faditor.transcript.TranscriptSharing.Result r = dry;
            String json = gson.toJson(p);
            writeProjectJson(p.getId(), json);
            FLog.i(TAG, "transcriptSharing: " + r + " for project " + p.getId()
                    + "; backup=" + backup.getName());
        } catch (Exception e) {
            FLog.w(TAG, "transcriptSharing failed (project left as loaded)", e);
        }
    }

    private void dedupTranscriptsWithBackup(@NonNull FaditorProject p, @NonNull File sourceFile) {
        try {
            if (p.isLoadedFromNewerVersion()) return;
            int removable = com.fadcam.ui.faditor.transcript.TranscriptDedup.countRemovable(p);
            if (removable <= 0) return;

            // 1) Timestamped backup of the exact bytes we loaded, verified.
            File backupsDir = new File(sourceFile.getParentFile(), "backups");
            if (!backupsDir.exists() && !backupsDir.mkdirs()) {
                FLog.w(TAG, "transcriptDedup: cannot create backups dir — skipping dedup");
                return;
            }
            String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(new java.util.Date());
            File backup = new File(backupsDir, "project-" + ts + ".json");
            try (java.io.FileInputStream in = new java.io.FileInputStream(sourceFile);
                 java.io.FileOutputStream out = new java.io.FileOutputStream(backup)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                out.getFD().sync();
            }
            if (!backup.exists() || backup.length() <= 0
                    || backup.length() != sourceFile.length()) {
                FLog.w(TAG, "transcriptDedup: backup verification FAILED ("
                        + backup + ") — skipping dedup");
                backup.delete();
                return;
            }

            // 2) Mutate the in-memory model (live/edited versions untouched).
            long beforeBytes = sourceFile.length();
            int removed = com.fadcam.ui.faditor.transcript.TranscriptDedup.dedupProject(p);

            // 3) Persist the slimmed project immediately so the shrink is real
            //    even if the user makes no edit this session.
            String json = gson.toJson(p);
            boolean ok = writeProjectJson(p.getId(), json);
            File after = new File(getProjectDir(p.getId()), PROJECT_FILE);
            FLog.i(TAG, "transcriptDedup: removed " + removed
                    + " duplicate transcript version(s); backup=" + backup.getName()
                    + "; bytes " + beforeBytes + " -> "
                    + (ok ? after.length() : beforeBytes + " (rewrite failed; memory-only)"));
        } catch (Exception e) {
            // Never let the migration break project loading.
            FLog.e(TAG, "transcriptDedup: failed — project loaded un-deduped", e);
        }
    }

    /**
     * {@code base}, or "base 2", "base 3"... when a project already has that name. Every blank
     * audio project was "Untitled audio", so the Library showed a row of identical names while the
     * folder files were numbered (Note 9, 10-28). Reads the project list: call it off the hot path.
     */
    @NonNull
    public String uniqueName(@NonNull String base) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (ProjectSummary s : listProjects()) taken.add(s.name.trim().toLowerCase(java.util.Locale.ROOT));
        if (!taken.contains(base.toLowerCase(java.util.Locale.ROOT))) return base;
        for (int i = 2; i < 10000; i++) {
            String n = base + " " + i;
            if (!taken.contains(n.toLowerCase(java.util.Locale.ROOT))) return n;
        }
        return base;
    }

    /**
     * List all saved projects, sorted by last modified (newest first).
     *
     * @return list of project summaries (lightweight — only metadata, no full load)
     */
    @NonNull
    public List<ProjectSummary> listProjects() {
        List<ProjectSummary> result = new ArrayList<>();

        File[] dirs = projectsRoot.listFiles(File::isDirectory);
        if (dirs == null) return result;

        for (File dir : dirs) {
            File file = new File(dir, PROJECT_FILE), bak = new File(dir, PROJECT_FILE + ".bak");
            if (!file.exists()) {
                synchronized (writeLock(dir)) { finishStoppedSave(dir, dir.getName()); }
            }
            // The list follows the opening: a project whose newest save is damaged opens from the save before it, so it
            // is listed from there. Read from project.json alone it was left out, and nobody could tap what would have
            // opened (12-23). With both damaged it is listed all the same, and the editor says so when it is opened.
            ProjectSummary s = summaryOf(dir, file);
            if (s == null) s = summaryOf(dir, bak);
            if (s == null && (file.exists() || bak.exists())) s = damagedSummary(dir, file.exists() ? file : bak);
            if (s != null) result.add(s);
        }

        // Sort by lastModified descending
        Collections.sort(result, (a, b) -> Long.compare(b.lastModified, a.lastModified));
        return result;
    }

    /** What can still be read of a damaged save: its name, when the cut came after it. */
    @NonNull
    private static ProjectSummary damagedSummary(@NonNull File dir, @NonNull File file) {
        String name = "Untitled";
        try (FileReader reader = new FileReader(file)) {
            char[] head = new char[4096];
            int n = Math.max(0, reader.read(head));
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"name\"\\s*:\\s*(\"(?:\\\\.|[^\"\\\\])*\")").matcher(new String(head, 0, n));
            if (m.find()) name = com.google.gson.JsonParser.parseString(m.group(1)).getAsString();
        } catch (Exception e) {
            FLog.w(TAG, "No name left in the damaged project " + dir.getName(), e);
        }
        return new ProjectSummary(dir.getName(), name, file.lastModified(), file.lastModified(), null);
    }

    /** The list's line for a project read from {@code file}, or null when that file is not there or not whole. */
    @Nullable
    private ProjectSummary summaryOf(@NonNull File dir, @NonNull File file) {
            if (!file.exists()) return null;
            try (FileReader reader = new FileReader(file)) {
                JsonObject json = gson.fromJson(reader, JsonObject.class);
                if (json == null) return null;

                String id = json.has("id") ? json.get("id").getAsString() : dir.getName();
                String name = hasValue(json, "name") ? json.get("name").getAsString() : "Untitled";
                long lastModified = hasValue(json, "lastModified")
                        ? json.get("lastModified").getAsLong()
                        : file.lastModified();
                long createdAt = json.has("createdAt")
                        ? json.get("createdAt").getAsLong()
                        : lastModified;

                // Get video URI from first clip (for thumbnail in future)
                String videoUri = null;
                // DR2-d (12-09): the cover is the first clip that is not the generated black spacer, else the
                // first picture layer (ProjectCover), so a blank audio project with a picture shows the picture.
                List<String> clipUris = new ArrayList<>();
                List<String> pictureUris = new ArrayList<>();
                if (hasValue(json, "timeline")) {
                    JsonObject timeline = json.getAsJsonObject("timeline");
                    if (hasValue(timeline, "clips")) {
                        JsonArray clips = timeline.getAsJsonArray("clips");
                        for (int i = 0; i < clips.size(); i++) {
                            JsonObject clip = clips.get(i).getAsJsonObject();
                            if (!hasValue(clip, "sourceUri")) continue;
                            // Resolve schema-v6 project://<relative> back to an absolute
                            // file:// path so the thumbnail extractor can read it.
                            String uri = fromStorageUri(dir, clip.get("sourceUri").getAsString()).toString();
                            if (i == 0) videoUri = uri;
                            clipUris.add(uri);
                        }
                    }
                    if (hasValue(timeline, "textOverlays")) {
                        for (JsonElement e : timeline.getAsJsonArray("textOverlays")) {
                            if (!e.isJsonObject() || !hasValue(e.getAsJsonObject(), "imageUri")) continue;
                            pictureUris.add(fromStorageUri(dir,
                                    e.getAsJsonObject().get("imageUri").getAsString()).toString());
                        }
                    }
                }

                return new ProjectSummary(id, name, createdAt, lastModified, videoUri,
                        ProjectCover.pick(clipUris, pictureUris));
            } catch (Exception e) {
                FLog.w(TAG, "Damaged save: " + dir.getName() + "/" + file.getName(), e);
                return null;
            }
    }

    /**
     * Delete a saved project.
     * Also cleans up any cached remuxed files for clips in this project.
     *
     * @param projectId the project ID to delete
     * @return true if deleted, false otherwise (with a Joy Creator folder: also when the project and
     *         every picture, clip and sound that lives only inside the app could not first be copied
     *         there, because then it could not be put back from Trash)
     */
    public boolean delete(@NonNull String projectId) {
        if (!getProjectDir(projectId).exists()) return false;
        // What goes to Trash must be the project as it is now, not as the last background copy
        // caught it (work-loss audit 2026-11-10), and with its media (bug hunt 11-15, A5): the tree
        // below is the app's only copy of anything the project made or imported into the app.
        // Folder I/O, so only off the main thread; both callers that delete for a person do so
        // from the folder's own thread.
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()
                && com.fadcam.joyfolder.studio.StudioMirror.deleteUnsafe(context, projectId)) {
            FLog.w(TAG, "Project kept: its folder copy or media could not be made safe first: " + projectId);
            return false;
        }

        // Try to load the project to get clip info for cache cleanup
        FaditorProject project = null;
        try {
            project = load(projectId);
        } catch (Exception e) {
            FLog.w(TAG, "Could not load project for cache cleanup: " + projectId, e);
        }
        
        // Clean up cache files for all clips in this project
        if (project != null && project.getTimeline() != null) {
            Timeline timeline = project.getTimeline();
            
            // Clean cache for video clips
            for (int i = 0; i < timeline.getClipCount(); i++) {
                Clip clip = timeline.getClip(i);
                if (clip != null) {
                    android.net.Uri sourceUri = clip.getSourceUri();
                    if (sourceUri != null) {
                        // Extract filename from URI to use as cache prefix
                        String filename = extractFilename(sourceUri.toString());
                        if (filename != null) {
                            String baseName = filename.substring(0, Math.max(filename.lastIndexOf('.'), filename.length()));
                            com.fadcam.playback.FragmentedMp4Remuxer remuxer =
                                    new com.fadcam.playback.FragmentedMp4Remuxer(context);
                            int deleted = remuxer.deleteCacheForPrefix(baseName);
                            if (deleted > 0) {
                                FLog.d(TAG, "Cleared " + deleted + " cache files for clip: " + filename);
                            }
                        }
                    }
                }
            }
            
            // Clean cache for audio clips
            List<AudioClip> audioClips = timeline.getAudioClips();
            if (audioClips != null) {
                for (AudioClip audioClip : audioClips) {
                    if (audioClip != null && audioClip.getSourceUri() != null) {
                        String filename = extractFilename(audioClip.getSourceUri().toString());
                        if (filename != null) {
                            String baseName = filename.substring(0, Math.max(filename.lastIndexOf('.'), filename.length()));
                            com.fadcam.playback.FragmentedMp4Remuxer remuxer =
                                    new com.fadcam.playback.FragmentedMp4Remuxer(context);
                            int deleted = remuxer.deleteCacheForPrefix(baseName);
                            if (deleted > 0) {
                                FLog.d(TAG, "Cleared " + deleted + " cache files for audio: " + filename);
                            }
                        }
                    }
                }
            }
        }
        
        // Now delete the project directory
        File dir = getProjectDir(projectId);
        if (!dir.exists()) return false;

        // The copy in the user's Joy Creator folder goes to its Trash, restorable for 30 days.
        com.fadcam.joyfolder.studio.StudioMirror.onProjectDeleted(context, projectId);

        // Delete everything in the directory, subfolders included (assets/, media/, backups/…).
        // Deleting only the top-level files left every subfolder, and the media in it, on disk forever.
        boolean deleted = deleteTree(dir);
        if (deleted) {
            FLog.i(TAG, "Project deleted: " + projectId);
        }
        return deleted;
    }

    private static boolean deleteTree(@NonNull File file) {
        File[] kids = file.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        return file.delete();
    }
    
    /**
     * Extract filename from a URI (file path or content URI).
     *
     * @param uri the URI string
     * @return the filename, or null if extraction failed
     */
    @Nullable
    private String extractFilename(@NonNull String uri) {
        try {
            if (uri.startsWith("file://")) {
                uri = uri.substring(7);  // Remove "file://" prefix
            } else if (uri.startsWith("content://")) {
                // For content URIs, try to extract the last path segment
                int lastSlash = uri.lastIndexOf('/');
                if (lastSlash >= 0) {
                    return uri.substring(lastSlash + 1);
                }
                return null;
            }
            
            int lastSlash = uri.lastIndexOf('/');
            if (lastSlash >= 0) {
                return uri.substring(lastSlash + 1);
            }
            return uri;
        } catch (Exception e) {
            FLog.w(TAG, "Could not extract filename from URI: " + uri, e);
            return null;
        }
    }

    /**
     * Check if a project exists on disk.
     */
    public boolean exists(@NonNull String projectId) {
        File dir = getProjectDir(projectId);
        return new File(dir, PROJECT_FILE).exists() || new File(dir, PROJECT_FILE + ".bak").exists();   // load opens either
    }

    /** {@link #exists} without making a whole storage first: the lobby asks it for each card it remembers, as the app starts. */
    public static boolean isOn(@NonNull Context context, @NonNull String projectId) {
        File dir = new File(new File(context.getFilesDir(), PROJECTS_DIR), projectId);
        return new File(dir, PROJECT_FILE).exists() || new File(dir, PROJECT_FILE + ".bak").exists();
    }

    // ── Serialization helpers (for snapshot capture) ─────────────────

    /**
     * Serialize a project to a JSON string.
     * Used by UndoManager's SnapshotRestorer to capture project state.
     *
     * @param project the project to serialize
     * @return JSON string representation
     */
    @NonNull
    public String toJson(@NonNull FaditorProject project) {
        return gson.toJson(project);
    }

    /** {@link #toJson} without the line breaks: the editor keeps one of these for every Undo step. */
    @NonNull
    public String toCompactJson(@NonNull FaditorProject project) {
        return compactGson.toJson(project);
    }

    /**
     * Deserialize a project from a JSON string.
     * Used by UndoManager's SnapshotRestorer to restore project state.
     *
     * @param json the JSON string to parse
     * @return the deserialized project, or null if parsing fails
     */
    @Nullable
    public FaditorProject fromJson(@NonNull String json) {
        try {
            FaditorProject p = gson.fromJson(json, FaditorProject.class);
            // Memory-only duplicate-transcript strip on EVERY snapshot restore:
            // persisted undo snapshots from before the dedup migration still
            // contain the stacked duplicates, and without this an undo would
            // resurrect them. Same conservative rule as the load migration
            // (live version kept by identity, edited versions never removed),
            // so the restored state the user sees is unchanged.
            if (p != null && !p.isLoadedFromNewerVersion()) {
                int removed = com.fadcam.ui.faditor.transcript.TranscriptDedup.dedupProject(p);
                if (removed > 0) {
                    FLog.i(TAG, "fromJson: stripped " + removed
                            + " duplicate transcript version(s) from snapshot");
                }
                // Re-share transcripts across clips, exactly as load() does. Deserialization
                // builds a FRESH NamedTranscript per clip, so a restored snapshot arrives as
                // per-clip forks rather than the one shared instance a clip cut from the same
                // source should hold. Without this, the v12 pool stops "paying" the moment a
                // snapshot is restored (the writer keys on instance identity), so the very
                // next save silently rewrites the project in the old duplicated shape and the
                // undo snapshots grow back with it — measured on the Note 9: 31,945 -> 37,684
                // bytes after a single cross-session undo. Restoring the sharing here keeps
                // the restore semantically identical (TranscriptSharing collapses forks of the
                // SAME id and unions legacy partitions) while keeping the file pooled.
                com.fadcam.ui.faditor.transcript.TranscriptSharing.Result shared =
                        com.fadcam.ui.faditor.transcript.TranscriptSharing.shareProject(p);
                if (shared.changedAnything()) {
                    FLog.d(TAG, "fromJson: re-shared transcripts in snapshot — " + shared);
                }
            }
            // A restored snapshot has fresh objects: followers find their parents again.
            if (p != null && p.getTimeline() != null) p.getTimeline().resolveSpaceLinks();
            return p;
        } catch (Exception e) {
            FLog.e(TAG, "Failed to deserialize project from JSON snapshot", e);
            return null;
        }
    }

    // ── Undo history persistence ─────────────────────────────────────

    private static final String UNDO_HISTORY_FILE = "undo_history.json";

    /**
     * Save undo history alongside the project.
     * Each entry stores a description and a project JSON snapshot.
     *
     * @param projectId the project ID
     * @param descriptions list of action descriptions (oldest first)
     * @param snapshots    list of project JSON snapshots (oldest first)
     * @return true if saved successfully
     */
    public boolean saveUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> descriptions,
                                   @NonNull List<String> snapshots) {
        return saveUndoHistory(projectId, descriptions, snapshots, Collections.emptyList());
    }

    /** @param aiFlags parallel to the other lists; marks steps the AI assistant made. */
    public boolean saveUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> descriptions,
                                   @NonNull List<String> snapshots,
                                   @NonNull List<Boolean> aiFlags) {
        return saveUndoHistory(projectId, descriptions, snapshots, aiFlags, Collections.emptyList());
    }

    /**
     * A step that was undone and can be redone, saved beside the undo steps (STU-UNDO-a). Undo
     * was saved with the project and redo was not, so one Undo press followed by leaving the
     * editor (or Android closing it) lost that step for good: reopened, Redo showed 0.
     */
    public static final class RedoStep {
        @NonNull public final String description;
        /** The project as it is after the undo (what Undo of the redone step goes back to). */
        @NonNull public final String before;
        /** The project with the step in it (what Redo restores). */
        @NonNull public final String after;
        public final boolean ai;

        public RedoStep(@NonNull String description, @NonNull String before,
                        @NonNull String after, boolean ai) {
            this.description = description;
            this.before = before;
            this.after = after;
            this.ai = ai;
        }
    }

    /** @param redo the steps Redo would bring back, the next one first. */
    public boolean saveUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> descriptions,
                                   @NonNull List<String> snapshots,
                                   @NonNull List<Boolean> aiFlags,
                                   @NonNull List<RedoStep> redo) {
        pendingUndoHistoryWrite.set(null); // an older queued write must not land on top of this one
        return writeUndoHistoryStreaming(projectId, descriptions, snapshots, aiFlags, redo);
    }

    /** The newest queued undo-history write; see {@link #saveUndoHistoryAsync}. */
    private final java.util.concurrent.atomic.AtomicReference<Runnable> pendingUndoHistoryWrite =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Async variant of {@link #saveUndoHistory}: the disk write runs on the
     * background serial executor. Only the list references are copied on the
     * caller thread (snapshot strings are immutable), so the caller pays
     * near-zero cost.
     */
    public void saveUndoHistoryAsync(@NonNull String projectId,
                                     @NonNull List<String> descriptions,
                                     @NonNull List<String> snapshots) {
        saveUndoHistoryAsync(projectId, descriptions, snapshots, Collections.emptyList());
    }

    /** @param aiFlags parallel to the other lists; marks steps the AI assistant made. */
    public void saveUndoHistoryAsync(@NonNull String projectId,
                                     @NonNull List<String> descriptions,
                                     @NonNull List<String> snapshots,
                                     @NonNull List<Boolean> aiFlags) {
        saveUndoHistoryAsync(projectId, descriptions, snapshots, aiFlags, Collections.emptyList());
    }

    /** @param redo the steps Redo would bring back, the next one first. */
    public void saveUndoHistoryAsync(@NonNull String projectId,
                                     @NonNull List<String> descriptions,
                                     @NonNull List<String> snapshots,
                                     @NonNull List<Boolean> aiFlags,
                                     @NonNull List<RedoStep> redo) {
        final List<String> descCopy = new ArrayList<>(descriptions);
        final List<String> snapCopy = new ArrayList<>(snapshots);
        final List<Boolean> aiCopy = new ArrayList<>(aiFlags);
        final List<RedoStep> redoCopy = new ArrayList<>(redo);
        // Each request queues behind the project save it goes with, but only the newest one
        // writes: a request that a later one replaced finds the slot changed and skips. A fast
        // run of edits on a project with a big history writes the file once rather than once
        // per edit, and the file never gets ahead of the project save it belongs to.
        final Runnable write = () -> writeUndoHistoryStreaming(projectId, descCopy, snapCopy, aiCopy, redoCopy);
        pendingUndoHistoryWrite.set(write);
        lastWrite = ioExecutor.submit(() -> {
            if (pendingUndoHistoryWrite.compareAndSet(write, null)) write.run();
        });
    }

    /**
     * Stream the undo history straight to disk with JsonWriter. The history can
     * total tens (formerly hundreds) of MB of snapshot strings; materializing it
     * as one concatenated String first (the old approach) needed a contiguous
     * allocation of the full serialized size and repeatedly OOM-crashed the app
     * on large projects.
     *
     * <p>Written to a temp file and then renamed over the old one, as project.json is: the
     * history is saved with every project save now, so a crash mid-write must leave the old
     * file or the new one, never a cut-off file that loads as no history at all.</p>
     */
    private boolean writeUndoHistoryStreaming(@NonNull String projectId,
                                              @NonNull List<String> descriptions,
                                              @NonNull List<String> snapshots,
                                              @NonNull List<Boolean> aiFlags,
                                              @NonNull List<RedoStep> redo) {
        File projectDir = getProjectDir(projectId);
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            FLog.e(TAG, "Failed to create project directory for undo history");
            return false;
        }
        File file = new File(projectDir, UNDO_HISTORY_FILE);
        File tmp = new File(projectDir, UNDO_HISTORY_FILE + ".tmp");
        int count = Math.min(descriptions.size(), snapshots.size());
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
             com.google.gson.stream.JsonWriter writer = new com.google.gson.stream.JsonWriter(
                new java.io.BufferedWriter(new java.io.OutputStreamWriter(
                        out, java.nio.charset.StandardCharsets.UTF_8), 64 * 1024))) {
            writer.beginArray();
            for (int i = 0; i < count; i++) {
                writer.beginObject();
                writer.name("description").value(descriptions.get(i));
                writer.name("snapshot").value(snapshots.get(i));
                // Written only when true: absent means user-authored, which is exactly what
                // every pre-existing sidecar contains.
                if (i < aiFlags.size() && Boolean.TRUE.equals(aiFlags.get(i))) {
                    writer.name("ai").value(true);
                }
                writer.endObject();
            }
            // Redo steps follow, the next one first. No "snapshot" key on purpose: a build from
            // before redo was saved skips them when it reads the file and drops them when it
            // writes it, so a redo step never outlives edits made by an older build.
            for (RedoStep r : redo) {
                writer.beginObject();
                writer.name("description").value(r.description);
                writer.name("redoBefore").value(r.before);
                writer.name("redoAfter").value(r.after);
                if (r.ai) writer.name("ai").value(true);
                writer.endObject();
            }
            writer.endArray();
            writer.flush();
            out.getFD().sync(); // the bytes reach the disk before the rename does
        } catch (IOException e) {
            FLog.e(TAG, "Failed to save undo history: " + projectId, e);
            tmp.delete();
            return false;
        }
        // On Android a rename replaces the old file in one step. Where it does not (a desktop JVM
        // running the harness), the old file goes first; the new one is already synced.
        if (!tmp.renameTo(file) && !(file.delete() && tmp.renameTo(file))) {
            FLog.e(TAG, "Failed to move undo history into place: " + projectId);
            tmp.delete();
            return false;
        }
        return true;
    }

    /**
     * Load undo history for a project.
     *
     * @param projectId the project ID
     * @param outDescriptions output list populated with descriptions (oldest first)
     * @param outSnapshots    output list populated with snapshots (oldest first)
     * @return true if loaded successfully, false if no history or error
     */
    public boolean loadUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> outDescriptions,
                                   @NonNull List<String> outSnapshots) {
        return loadUndoHistory(projectId, outDescriptions, outSnapshots, new ArrayList<>());
    }

    /** @param outAiFlags populated parallel to the others; absent "ai" reads as false. */
    public boolean loadUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> outDescriptions,
                                   @NonNull List<String> outSnapshots,
                                   @NonNull List<Boolean> outAiFlags) {
        return loadUndoHistory(projectId, outDescriptions, outSnapshots, outAiFlags, new ArrayList<>());
    }

    /** @param outRedo the saved redo steps, the next one first (see {@link RedoStep}). */
    public boolean loadUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> outDescriptions,
                                   @NonNull List<String> outSnapshots,
                                   @NonNull List<Boolean> outAiFlags,
                                   @NonNull List<RedoStep> outRedo) {
        File file = new File(getProjectDir(projectId), UNDO_HISTORY_FILE);
        if (!file.exists()) {
            FLog.d(TAG, "No undo history found for: " + projectId);
            return false;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonArray historyArray = gson.fromJson(reader, JsonArray.class);
            if (historyArray == null) return false;

            for (int i = 0; i < historyArray.size(); i++) {
                JsonObject entry = historyArray.get(i).getAsJsonObject();
                String desc = hasValue(entry, "description")
                        ? entry.get("description").getAsString() : "Unknown";
                String snap = hasValue(entry, "snapshot")
                        ? entry.get("snapshot").getAsString() : null;
                boolean ai = hasValue(entry, "ai") && entry.get("ai").getAsBoolean();
                if (snap != null) {
                    outDescriptions.add(desc);
                    outSnapshots.add(snap);
                    outAiFlags.add(ai);
                } else if (hasValue(entry, "redoBefore") && hasValue(entry, "redoAfter")) {
                    outRedo.add(new RedoStep(desc, entry.get("redoBefore").getAsString(),
                            entry.get("redoAfter").getAsString(), ai));
                }
            }
            FLog.d(TAG, "Loaded " + outDescriptions.size() + " undo and " + outRedo.size()
                    + " redo history entries for: " + projectId);
            return !outDescriptions.isEmpty() || !outRedo.isEmpty();
        } catch (Exception e) {
            FLog.e(TAG, "Failed to load undo history: " + projectId, e);
            return false;
        }
    }

    // ── Internal ─────────────────────────────────────────────────────

    @NonNull
    private File getProjectDir(@NonNull String projectId) {
        return new File(projectsRoot, projectId);
    }

    /** A project's own folder (P070: Joybot's kept chat sits there, so it goes wherever the project goes). */
    @NonNull
    public File projectFolder(@NonNull String projectId) {
        return getProjectDir(projectId);
    }

    /**
     * The on-disk directory for a project (created on demand). Slide HTML and the
     * slide render cache live under here so they travel with the project.
     */
    @NonNull
    public File projectDir(@NonNull String projectId) {
        File dir = getProjectDir(projectId);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    // ── Relative asset paths (schema v6) ─────────────────────────────

    private static final String PROJECT_URI_PREFIX =
            com.fadcam.ui.faditor.model.FaditorProject.PROJECT_URI_SCHEME + "://";

    /**
     * Convert a runtime URI to its on-disk storage form. A {@code file://} URI that
     * points inside the project directory is rewritten to {@code project://<relative>}
     * so the project bundle is portable; everything else is stored verbatim.
     */
    @Nullable
    private String toStorageUri(@NonNull File projectDir, @Nullable String uriStr) {
        if (uriStr == null) return null;
        if (uriStr.startsWith("file://")) {
            String path = Uri.parse(uriStr).getPath();
            if (path != null) {
                String base = projectDir.getAbsolutePath();
                if (path.startsWith(base + File.separator)) {
                    String rel = path.substring(base.length() + 1).replace(File.separatorChar, '/');
                    return PROJECT_URI_PREFIX + rel;
                }
            }
        }
        return uriStr;
    }

    /**
     * Resolve a stored URI back to a runtime URI. {@code project://<relative>} is
     * resolved against the current project directory (absolute {@code file://});
     * everything else is parsed verbatim.
     */
    @NonNull
    private Uri fromStorageUri(@NonNull File projectDir, @NonNull String stored) {
        if (stored.startsWith(PROJECT_URI_PREFIX)) {
            String rel = stored.substring(PROJECT_URI_PREFIX.length());
            return Uri.fromFile(new File(projectDir, rel));
        }
        return Uri.parse(stored);
    }

    @NonNull
    private Gson createGson() {
        return gsonBuilder().setPrettyPrinting().create();
    }

    private GsonBuilder gsonBuilder() {
        return new GsonBuilder()
                .registerTypeAdapter(Uri.class, new UriAdapter())
                .registerTypeAdapter(FaditorProject.class, new ProjectSerializer())
                .registerTypeAdapter(FaditorProject.class, new ProjectDeserializer());
    }

    // ── Gson adapters ────────────────────────────────────────────────

    /**
     * Serializes/deserializes Android Uri as a plain string.
     */
    private static class UriAdapter
            implements JsonSerializer<Uri>, JsonDeserializer<Uri> {

        @Override
        public JsonElement serialize(Uri src, Type typeOfSrc,
                                     JsonSerializationContext context) {
            return context.serialize(src.toString());
        }

        @Override
        public Uri deserialize(JsonElement json, Type typeOfT,
                               JsonDeserializationContext context) throws JsonParseException {
            return Uri.parse(json.getAsString());
        }
    }

    /** Parse a JSON words array (keys t/s/e/x) into a Transcript. */
    @NonNull
    private static com.fadcam.ui.faditor.transcript.Transcript parseWordsArray(
            @NonNull JsonArray wordsArr) {
        com.fadcam.ui.faditor.transcript.Transcript tr =
                new com.fadcam.ui.faditor.transcript.Transcript();
        for (int w = 0; w < wordsArr.size(); w++) {
            JsonObject wj = wordsArr.get(w).getAsJsonObject();
            tr.words.add(new com.fadcam.ui.faditor.transcript.TranscriptWord(
                    wj.get("t").getAsString(),
                    wj.get("s").getAsLong(),
                    wj.get("e").getAsLong(),
                    hasValue(wj, "x") && wj.get("x").getAsBoolean(),
                    hasValue(wj, "b") && wj.get("b").getAsBoolean(),
                    hasValue(wj, "bold") && wj.get("bold").getAsBoolean()));
        }
        return tr;
    }

    /**
     * SPEC_TIMER_OBJECT: written ONLY for a timer overlay, so every project that has no
     * timer keeps byte-identical JSON (same discipline as {@code overlayAudioEnabled} and
     * the objHidden/objLocked pair). Enum names are stored, not ordinals — reordering an
     * enum must never silently reinterpret existing projects.
     */
    private static void serializeTimerSpec(JsonObject parentJson,
            com.fadcam.ui.faditor.model.TimerSpec spec) {
        if (spec == null) return;
        JsonObject t = new JsonObject();
        t.addProperty("direction", spec.getDirection().name());
        t.addProperty("basis", spec.getBasis().name());
        t.addProperty("showHours", spec.isShowHours());
        t.addProperty("showMinutes", spec.isShowMinutes());
        t.addProperty("showSeconds", spec.isShowSeconds());
        t.addProperty("precision", spec.getPrecision().name());
        parentJson.add("timer", t);
    }

    /** Inverse of {@link #serializeTimerSpec}; unknown enum names degrade to defaults. */
    @Nullable
    private static com.fadcam.ui.faditor.model.TimerSpec deserializeTimerSpec(JsonObject o) {
        if (o == null || !hasValue(o, "timer") || !o.get("timer").isJsonObject()) return null;
        JsonObject t = o.getAsJsonObject("timer");
        com.fadcam.ui.faditor.model.TimerSpec spec =
                new com.fadcam.ui.faditor.model.TimerSpec();
        if (hasValue(t, "direction")) {
            try {
                spec.setDirection(com.fadcam.ui.faditor.model.TimerSpec.Direction
                        .valueOf(t.get("direction").getAsString()));
            } catch (IllegalArgumentException ignored) { }
        }
        if (hasValue(t, "basis")) {
            try {
                spec.setBasis(com.fadcam.ui.faditor.model.TimerSpec.Basis
                        .valueOf(t.get("basis").getAsString()));
            } catch (IllegalArgumentException ignored) { }
        }
        if (hasValue(t, "precision")) {
            try {
                spec.setPrecision(com.fadcam.ui.faditor.model.TimerSpec.Precision
                        .valueOf(t.get("precision").getAsString()));
            } catch (IllegalArgumentException ignored) { }
        }
        if (hasValue(t, "showHours")) spec.setShowHours(t.get("showHours").getAsBoolean());
        if (hasValue(t, "showMinutes")) spec.setShowMinutes(t.get("showMinutes").getAsBoolean());
        if (hasValue(t, "showSeconds")) spec.setShowSeconds(t.get("showSeconds").getAsBoolean());
        return spec;
    }

    private static void serializeGeneratedSource(JsonObject parentJson,
            com.fadcam.ui.faditor.model.GeneratedSource gs) {
        if (gs == null) return;
        JsonObject g = new JsonObject();
        g.addProperty("kind", gs.kind);
        g.addProperty("mode", gs.mode);
        g.addProperty("htmlUri", gs.htmlUri);
        g.addProperty("contentHash", gs.contentHash);
        if (gs.renderCacheUri != null) g.addProperty("renderCacheUri", gs.renderCacheUri);
        if (gs.renderSequenceDir != null) g.addProperty("renderSequenceDir", gs.renderSequenceDir);
        g.addProperty("authoredDurationMs", gs.authoredDurationMs);
        g.addProperty("width", gs.width);
        g.addProperty("height", gs.height);
        if (gs.styleHint != null) g.addProperty("styleHint", gs.styleHint);
        if (gs.sourceModel != null) g.addProperty("sourceModel", gs.sourceModel);
        if (gs.freezeStartMs != 0) g.addProperty("freezeStartMs", gs.freezeStartMs);
        if (gs.freezeEndMs != 0) g.addProperty("freezeEndMs", gs.freezeEndMs);
        if (gs.renderStateHash != null) g.addProperty("renderStateHash", gs.renderStateHash);
        parentJson.add("generatedSource", g);
    }

    @Nullable
    private static com.fadcam.ui.faditor.model.GeneratedSource deserializeGeneratedSource(
            JsonObject g) {
        if (g == null || !hasValue(g, "htmlUri") || !hasValue(g, "contentHash")) return null;
        com.fadcam.ui.faditor.model.GeneratedSource gs =
                new com.fadcam.ui.faditor.model.GeneratedSource();
        if (hasValue(g, "kind")) gs.kind = g.get("kind").getAsString();
        if (hasValue(g, "mode")) gs.mode = g.get("mode").getAsString();
        gs.htmlUri = g.get("htmlUri").getAsString();
        gs.contentHash = g.get("contentHash").getAsString();
        if (hasValue(g, "renderCacheUri")) gs.renderCacheUri = g.get("renderCacheUri").getAsString();
        if (hasValue(g, "renderSequenceDir")) gs.renderSequenceDir = g.get("renderSequenceDir").getAsString();
        if (hasValue(g, "authoredDurationMs")) gs.authoredDurationMs = g.get("authoredDurationMs").getAsLong();
        if (hasValue(g, "width")) gs.width = g.get("width").getAsInt();
        if (hasValue(g, "height")) gs.height = g.get("height").getAsInt();
        if (hasValue(g, "styleHint")) gs.styleHint = g.get("styleHint").getAsString();
        if (hasValue(g, "sourceModel")) gs.sourceModel = g.get("sourceModel").getAsString();
        if (hasValue(g, "freezeStartMs")) gs.freezeStartMs = g.get("freezeStartMs").getAsLong();
        if (hasValue(g, "freezeEndMs")) gs.freezeEndMs = g.get("freezeEndMs").getAsLong();
        if (hasValue(g, "renderStateHash")) gs.renderStateHash = g.get("renderStateHash").getAsString();
        return gs;
    }

    // ── Schema-v8 layer (Track/TimedItem) serialization (PLAN Part 2 + §4.2) ──

    /**
     * Predicate deciding v7-vs-v8 stamping (PLAN §4.1(1)). Returns true only when the
     * project uses a layer feature an old build cannot represent — i.e. anything BEYOND
     * the auto-migrated single TEXT layer + single AUDIO track with all-default metadata:
     * a non-"ripple" ripple mode, any extra layer/audio track, any non-default track
     * flag/name/zIndex, any TimedItem with a non-NORMAL blend, any TimedItem transform,
     * or any non-zero zHint. Otherwise the project is fully re-expressible as v7 flat
     * lists and is stamped 7 so old builds open it losslessly.
     *
     * <p>M10 addition: any {@link com.fadcam.ui.faditor.layers.LayerTrackDef} (a
     * user-created track — see {@code Timeline#createLayerTrack}) is itself a real
     * layer feature even before anything is dragged into it (an old build has no way
     * to represent "an empty second text track exists"), so it is checked directly
     * rather than only via the resulting track COUNT (a still-empty user-created
     * track does not change {@code getLayers().size()} beyond 1 unless the default
     * bucket is also non-empty — the direct check below covers that gap).</p>
     */
    /**
     * True when ANY clip — master track or overlay — carries a compositing spec that would
     * serialize a v13-only key. Both clip lists are walked because a mask can live on either;
     * checking only the overlays is the shape of bug that leaves a master-track mask unstamped.
     *
     * @see CompositingSpec#needsSchema13()
     */
    private static boolean usesMultiShapeMaskFeatures(@NonNull FaditorProject project) {
        Timeline tl = project.getTimeline();
        for (Clip c : tl.getClips()) {
            com.fadcam.ui.faditor.model.CompositingSpec s = c.getCompositing();
            if (s != null && s.needsSchema13()) return true;
        }
        for (Clip c : tl.getOverlayClips()) {
            com.fadcam.ui.faditor.model.CompositingSpec s = c.getCompositing();
            if (s != null && s.needsSchema13()) return true;
        }
        return false;
    }

    private static boolean usesLayerFeatures(@NonNull FaditorProject project) {
        Timeline tl = project.getTimeline();
        if (!"ripple".equals(tl.getRippleMode())) return true;
        if (!tl.getExtraLayerTracks().isEmpty()) return true;
        // M-COMP-2: a floating overlay-video (PiP) clip is a layer feature an old
        // build cannot represent — stamp v8.
        if (!tl.getOverlayClips().isEmpty()) return true;
        // PHASE-P P1: a renamed DEFAULT track (TrackFlags.customName) is a layer
        // feature an old build can't represent — stamp v8.
        for (com.fadcam.ui.faditor.layers.TrackFlags f : tl.getAllTrackFlags().values()) {
            if (f.customName != null && !f.customName.isEmpty()) return true;
        }
        // The migration produces at most ONE TEXT layer and ONE AUDIO track; more than
        // that means a real multi-track project (belt-and-suspenders with the check
        // above — also catches any non-default layerId that lacks a def, defensively).
        if (tl.getLayers().size() > 1) return true;
        if (tl.getAudioTracks().size() > 1) return true;
        for (com.fadcam.ui.faditor.layers.Track t : tl.getLayers()) {
            if (trackUsesFeatures(t)) return true;
        }
        for (com.fadcam.ui.faditor.layers.Track t : tl.getAudioTracks()) {
            if (trackUsesFeatures(t)) return true;
        }
        // Master track: only its per-item metadata (blend/transform/zHint) matters —
        // its item set is exactly the flat clips list.
        if (trackUsesFeatures(tl.getMasterTrack())) return true;
        return false;
    }

    /** True if this track carries any non-default metadata beyond the plain migration. */
    private static boolean trackUsesFeatures(@NonNull com.fadcam.ui.faditor.layers.Track t) {
        if (t.getZIndex() != 0 || t.isCollapsed() || t.isHidden()
                || t.isLocked() || t.isMuted()) {
            return true;
        }
        for (com.fadcam.ui.faditor.layers.TimedItem item : t.getItems()) {
            if (item.getBlendMode() != com.fadcam.ui.faditor.layers.BlendMode.NORMAL) return true;
            if (item.hasTransform()) return true;
            if (item.getZHint() != 0) return true;
        }
        return false;
    }

    @NonNull
    private static JsonObject serializeTrack(@NonNull com.fadcam.ui.faditor.layers.Track t) {
        JsonObject tj = new JsonObject();
        tj.addProperty("id", t.getId());
        tj.addProperty("kind", t.getKind().name());
        tj.addProperty("name", t.getName());
        tj.addProperty("zIndex", t.getZIndex());
        tj.addProperty("collapsed", t.isCollapsed());
        tj.addProperty("hidden", t.isHidden());
        tj.addProperty("locked", t.isLocked());
        tj.addProperty("muted", t.isMuted());
        JsonArray itemsArr = new JsonArray();
        for (com.fadcam.ui.faditor.layers.TimedItem item : t.getItems()) {
            itemsArr.add(serializeTimedItem(item));
        }
        tj.add("items", itemsArr);
        return tj;
    }

    /**
     * Restore one serialized track's flags (collapsed/hidden/locked/muted/zIndex) into
     * {@link Timeline}'s persistent trackFlags side-table (M6; PLAN Part 7 M6 scope 3).
     * {@code .has()}-guarded per field so older-shaped entries degrade to defaults.
     * A no-op (and never creates an entry) when the track carries only default flags,
     * matching {@link Timeline#pruneDefaultTrackFlags()} so re-saving stays minimal.
     */
    private static void restoreTrackFlags(@NonNull Timeline timeline, @NonNull JsonObject tj) {
        if (!tj.has("id")) return;
        String id = tj.get("id").getAsString();
        boolean collapsed = hasValue(tj, "collapsed") && tj.get("collapsed").getAsBoolean();
        boolean hidden = hasValue(tj, "hidden") && tj.get("hidden").getAsBoolean();
        boolean locked = hasValue(tj, "locked") && tj.get("locked").getAsBoolean();
        boolean muted = hasValue(tj, "muted") && tj.get("muted").getAsBoolean();
        int zIndex = hasValue(tj, "zIndex") ? tj.get("zIndex").getAsInt() : 0;
        if (!collapsed && !hidden && !locked && !muted && zIndex == 0) return;
        com.fadcam.ui.faditor.layers.TrackFlags flags = timeline.getOrCreateTrackFlags(id);
        flags.collapsed = collapsed;
        flags.hidden = hidden;
        flags.locked = locked;
        flags.muted = muted;
        flags.zIndex = zIndex;
    }

    @NonNull
    private static JsonObject serializeTimedItem(
            @NonNull com.fadcam.ui.faditor.layers.TimedItem item) {
        JsonObject ij = new JsonObject();
        ij.addProperty("id", item.getId());
        ij.addProperty("timelineStartMs", item.getTimelineStartMs());
        ij.addProperty("zHint", item.getZHint());
        ij.addProperty("blendMode", item.getBlendMode().name());
        // Payload discriminator — the payload itself lives in the flat lists (dual-write);
        // here we only record which flat object this item wraps, by id.
        ij.addProperty("payloadKind", item.payloadKind());
        String payloadId = null;
        if (item.getClip() != null) payloadId = item.getClip().getId();
        else if (item.getTextOverlay() != null) payloadId = item.getTextOverlay().getId();
        else if (item.getAudioClip() != null) payloadId = item.getAudioClip().getId();
        if (payloadId != null) ij.addProperty("payloadId", payloadId);
        // transform: reuse the EXACT overlay-keyframes JSON shape (see ~928-945:
        // { property: [ {t,v,e}, ... ] }).
        if (item.hasTransform()) {
            JsonObject tracksJson = new JsonObject();
            for (com.fadcam.ui.faditor.keyframe.KeyframeTrack tr : item.getTransform().tracks()) {
                if (tr.isEmpty()) continue;
                JsonArray kfArr = new JsonArray();
                for (com.fadcam.ui.faditor.keyframe.Keyframe k : tr.keyframes) {
                    JsonObject kj = new JsonObject();
                    kj.addProperty("t", k.timeMs);
                    kj.addProperty("v", k.value);
                    kj.addProperty("e", k.easing.name());
                    kfArr.add(kj);
                }
                tracksJson.add(tr.property, kfArr);
            }
            ij.add("transform", tracksJson);
        }
        return ij;
    }

    /**
     * Serialize ONE {@link Clip} to its project.json object. Extracted VERBATIM from
     * the master-clips loop (M-COMP-2 refactor) so master clips and floating
     * {@code overlayClips} share a single serializer — field order and every
     * conditional are unchanged, keeping master-clip JSON byte-identical. The
     * overlay-only fields at the end are guarded on {@code layerId != null}, which
     * is never true for a master clip.
     */
    @NonNull
    private JsonObject serializeClipObject(@NonNull File projectDir, @NonNull Clip clip) {
        return serializeClipObject(projectDir, clip, null);
    }

    /**
     * @param pool when non-null, transcript versions are interned into it and the clip carries
     *             {@code transcriptRefs} instead of a full inline copy (see
     *             {@link com.fadcam.ui.faditor.transcript.TranscriptPoolCodec}). Null keeps the
     *             historical inline shape byte-for-byte.
     */
    @NonNull
    private JsonObject serializeClipObject(
            @NonNull File projectDir, @NonNull Clip clip,
            @Nullable com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.Pool pool) {
        JsonObject clipJson = new JsonObject();
        clipJson.addProperty("id", clip.getId());
        clipJson.addProperty("sourceUri", toStorageUri(projectDir, clip.getSourceUri().toString()));
        clipJson.addProperty("imageClip", clip.isImageClip());
        clipJson.addProperty("inPointMs", clip.getInPointMs());
        clipJson.addProperty("outPointMs", clip.getOutPointMs());
        clipJson.addProperty("sourceDurationMs", clip.getSourceDurationMs());
        clipJson.addProperty("speedMultiplier", clip.getSpeedMultiplier());
        clipJson.addProperty("audioMuted", clip.isAudioMuted());
        clipJson.addProperty("volumeLevel", clip.getVolumeLevel());
        clipJson.addProperty("rotationDegrees", clip.getRotationDegrees());
        clipJson.addProperty("flipHorizontal", clip.isFlipHorizontal());
        clipJson.addProperty("flipVertical", clip.isFlipVertical());
        clipJson.addProperty("cropPreset", clip.getCropPreset());
        clipJson.addProperty("cropLeft", clip.getCropLeft());
        clipJson.addProperty("cropTop", clip.getCropTop());
        clipJson.addProperty("cropRight", clip.getCropRight());
        clipJson.addProperty("cropBottom", clip.getCropBottom());
        // §4.5 per-object eye/lock — write-if-true keeps master-clip JSON byte-identical.
        if (clip.isHiddenObject()) clipJson.addProperty("objHidden", true);
        if (clip.isLockedObject()) clipJson.addProperty("objLocked", true);
        // Written beside objLocked because Clip is HAND-serialized here, not reflected by gson.
        // Adding the field to the model was not enough: the toggle worked, the badge appeared,
        // and the flag evaporated on save — the object went back to catching taps with no badge
        // and no explanation. Omit-at-default, so an untouched project is byte-identical.
        if (clip.isPassThrough()) clipJson.addProperty("objPassThrough", true);
        // FADE_KNOBS §2.5 master/overlay fade-to-black (tolerant, absent = 0).
        if (clip.getMasterFadeInMs() != 0) clipJson.addProperty("masterFadeInMs", clip.getMasterFadeInMs());
        if (clip.getMasterFadeOutMs() != 0) clipJson.addProperty("masterFadeOutMs", clip.getMasterFadeOutMs());
        if (!clip.getRemovedSpans().isEmpty()) {
            JsonArray spans = new JsonArray();
            for (long[] s : clip.getRemovedSpans()) {
                JsonArray pair = new JsonArray();
                pair.add(s[0]);
                pair.add(s[1]);
                spans.add(pair);
            }
            clipJson.add("removedSpans", spans);
        }
        // Transcript versions (word timings + struck state) so reopening
        // never re-transcribes and captions can be rebuilt for export.
        java.util.List<com.fadcam.ui.faditor.transcript.NamedTranscript> versions =
                clip.getTranscripts();
        if (!versions.isEmpty()) {
            JsonArray versionsArr = new JsonArray();
            for (com.fadcam.ui.faditor.transcript.NamedTranscript nt : versions) {
                if (pool != null) {
                    versionsArr.add(pool.intern(nt));
                } else {
                    versionsArr.add(
                            com.fadcam.ui.faditor.transcript.TranscriptPoolCodec
                                    .serializeVersion(nt));
                }
            }
            clipJson.add(pool != null
                            ? com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.REFS_KEY
                            : com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.INLINE_KEY,
                    versionsArr);
            clipJson.addProperty("activeTranscript", clip.getActiveTranscriptIndex());
        }
        if (clip.getDisplayName() != null) {
            clipJson.addProperty("displayName", clip.getDisplayName());
        }
        // The person's own name (NOT displayName, which is the original file name). Additive:
        // omitted when none, so an old project re-saves without a spurious "name".
        if (clip.getName() != null) {
            clipJson.addProperty("name", clip.getName());
        }
        // Caption settings — legacy scalars (kept for one release so old builds still open new files).
        clipJson.addProperty("captionsEnabled", clip.isCaptionsEnabled());
        clipJson.addProperty("captionStyleId", clip.getCaptionStyleId());
        clipJson.addProperty("captionCenterX", clip.getCaptionCenterX());
        clipJson.addProperty("captionCenterY", clip.getCaptionCenterY());
        clipJson.addProperty("captionSizeFraction", clip.getCaptionSizeFraction());
        // New: caption bindings ( SPEC_20260829_CAPTION_LAYERS ). Written when non-empty; absent for every
        // project that predates this feature so JSON stays byte-identical.
        if (!clip.getCaptionBindings().isEmpty()) {
            JsonArray bindingsArr = new JsonArray();
            for (Clip.CaptionBinding b : clip.getCaptionBindings()) {
                JsonObject bj = new JsonObject();
                bj.addProperty("transcriptId", b.transcriptId);
                bj.addProperty("styleId", b.styleId);
                bj.addProperty("enabled", b.enabled);
                bj.addProperty("centerX", b.centerX);
                bj.addProperty("centerY", b.centerY);
                bj.addProperty("sizeFraction", b.sizeFraction);
                bj.addProperty("label", b.label);
                if (b.fadeInMs != 0) bj.addProperty("fadeInMs", b.fadeInMs);
                if (b.fadeOutMs != 0) bj.addProperty("fadeOutMs", b.fadeOutMs);
                if (b.boxWidthFraction != 0.9f) bj.addProperty("boxW", b.boxWidthFraction);
                if (b.anchor != 0) bj.addProperty("anchor", b.anchor);
                if (b.justify != 0) bj.addProperty("justify", b.justify);
                bindingsArr.add(bj);
            }
            clipJson.add("captionBindings", bindingsArr);
        }
        // Caption text animation (SPEC_TEXT_ANIMATION). Written SPARSELY — omitted entirely at
        // the defaults — so every project made before this feature stays byte-identical and no
        // schema bump is needed. Same idiom as GeneratedSource.freezeStartMs/freezeEndMs.
        if (!"NONE".equals(clip.getCaptionAnimPreset())) {
            clipJson.addProperty("captionAnimPreset", clip.getCaptionAnimPreset());
        }
        if (!"WORD".equals(clip.getCaptionAnimGranularity())) {
            clipJson.addProperty("captionAnimGranularity", clip.getCaptionAnimGranularity());
        }
        if (clip.getCaptionAnimInPct() != 0f) {
            clipJson.addProperty("captionAnimInPct", clip.getCaptionAnimInPct());
        }
        if (clip.getCaptionAnimOutPct() != 0f) {
            clipJson.addProperty("captionAnimOutPct", clip.getCaptionAnimOutPct());
        }
        // Audio ducking and punch-in zoom (schema v2)
        if (clip.getZoomLevel() > 1.0f) {
            clipJson.addProperty("zoomLevel", clip.getZoomLevel());
            clipJson.addProperty("zoomCenterX", clip.getZoomCenterX());
            clipJson.addProperty("zoomCenterY", clip.getZoomCenterY());
        }
        if (clip.getLoopMode() != com.fadcam.ui.faditor.model.Clip.LOOP_MODE_OFF) {
            clipJson.addProperty("loopMode", clip.getLoopMode());
            clipJson.addProperty("loopBeforeMs", clip.getLoopBeforeMs());
            clipJson.addProperty("loopAfterMs", clip.getLoopAfterMs());
        }
        // Pitch compensation (review fix 2026-07-05: the quickwin batch added the
        // field + UI + export wiring but never persisted it, so unchecking silently
        // reverted on reload). Default true → written only when non-default, keeping
        // every pre-existing project's JSON byte-identical.
        if (!clip.isPitchCompensationEnabled()) {
            clipJson.addProperty("pitchCompensation", false);
        }
        if (clip.hasOpacityKeyframes()) {
            JsonArray kfArr = new JsonArray();
            for (com.fadcam.ui.faditor.model.Clip.OpacityKeyframe kf
                    : clip.getOpacityKeyframes()) {
                JsonObject kfJson = new JsonObject();
                kfJson.addProperty("t", kf.timeMs);
                kfJson.addProperty("o", kf.opacity);
                kfArr.add(kfJson);
            }
            clipJson.add("opacityKeyframes", kfArr);
        }
        if (clip.hasVolumeKeyframes()) {
            JsonArray kfArr = new JsonArray();
            for (com.fadcam.ui.faditor.model.Clip.VolumeKeyframe kf
                    : clip.getVolumeKeyframes()) {
                JsonObject kfJson = new JsonObject();
                kfJson.addProperty("t", kf.timeMs);
                kfJson.addProperty("v", kf.volume);
                kfArr.add(kfJson);
            }
            clipJson.add("volumeKeyframes", kfArr);
        }
        if (clip.hasCaptionStyleKeyframes()) {
            JsonArray kfArr = new JsonArray();
            for (com.fadcam.ui.faditor.model.Clip.CaptionStyleKeyframe kf
                    : clip.getCaptionStyleKeyframes()) {
                JsonObject kfJson = new JsonObject();
                kfJson.addProperty("t", kf.timeMs);
                kfJson.addProperty("s", kf.styleId);
                kfArr.add(kfJson);
            }
            clipJson.add("captionStyleKeyframes", kfArr);
        }
        serializeEffectStack(clipJson, clip.getEffectStack());
        serializeGeneratedSource(clipJson, clip.getGeneratedSource());
        // Per-item compositing spec (masks/chroma-key/matte) — omitted when
        // absent, so pre-existing JSON stays byte-identical.
        com.fadcam.ui.faditor.model.CompositingSpec comp = clip.getCompositing();
        if (comp != null && !comp.isEmpty()) {
            clipJson.add("compositing", comp.toJson());
        }
        // SPEC ZB — the clip's own distortion, written with EXACTLY the sprite contract
        // (see the sprite block below): eight sparse keys via CornerPin.jsonKeyFor, each
        // present only when that corner is off zero, plus a "mesh" object only when a bend
        // is authored (MeshWarpSpec.toJson returns null for identity). A clip with no warp
        // adds not one byte and round-trips byte-identically, and a reader that predates
        // this drops both members without noticing. The eight KEYFRAME tracks need no code
        // here: KeyframeCodec already writes any track name in overlayTransform or
        // spineTransform. One set of keys serves PiP and spine alike, because both are Clip.
        for (int pc = 0; pc < 4; pc++) {
            for (int pa = 0; pa < 2; pa++) {
                float pv = clip.getCornerPin(pc, pa);
                if (pv != 0f) {
                    clipJson.addProperty(com.fadcam.ui.faditor.model.CornerPin
                            .jsonKeyFor(pc, pa), pv);
                }
            }
        }
        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec clipMesh = clip.getMesh();
        if (clipMesh != null) {
            try {
                JsonObject mj = clipMesh.toJson();
                if (mj != null) clipJson.add("mesh", mj);
            } catch (Exception ignored) {
                // A bend that cannot serialize costs the bend, never the clip.
            }
        }
        // P010 stage 2: a video PiP's pin rig ("puppet"), the picture overlay's own codec and
        // omit-empty rule (null for a rig with no pins), so an unrigged clip adds no byte.
        try {
            JsonObject pj = com.fadcam.ui.faditor.puppet.PuppetRigJson.toJson(clip.getPuppet());
            if (pj != null) clipJson.add("puppet", pj);
        } catch (Exception ignored) {
            // A rig that cannot serialize costs the rig, never the clip.
        }
        // Per-object FX (M7). Additive: written only when the clip actually has effects, so
        // every clip authored before them stays byte-identical.
        if (clip.hasActiveFx() || (clip.getFx() != null && !clip.getFx().isEmpty())) {
            clipJson.add("fx", clip.getFx().toJson());
        }
        // ── Floating overlay-video fields (M-COMP-2).
        //
        // ⚠ These used to be gated ENTIRELY on `layerId != null`, which was safe only while a
        // clip could never move between the spine and a layer. M12 makes that move a one-tap
        // action, and the gate then becomes silent PERMANENT data loss: promote a keyframed PiP
        // to the spine and the very next autosave drops its whole transform envelope, its blend
        // mode and its audio opt-in — with no undo able to bring them back after the save.
        // Found by adversarial review 2026-08-03.
        //
        // So only `layerId`/`overlayStartMs` — which genuinely mean nothing on the spine — stay
        // gated. The rest are written whenever they hold a NON-DEFAULT value, which keeps every
        // pre-existing project byte-identical (a master clip that never was a PiP has all
        // defaults and still writes nothing) while making the round trip lossless.
        if (clip.getLayerId() != null) {
            clipJson.addProperty("layerId", clip.getLayerId());
            clipJson.addProperty("overlayStartMs", clip.getOverlayStartMs());
        }
        {
            // SPEC_PIP_AUDIO: opt-in PiP audio. Written ONLY when true so every existing
            // project's JSON (and its export) stays byte-identical; absent => false.
            if (clip.isOverlayAudioEnabled()) {
                clipJson.addProperty("overlayAudioEnabled", true);
            }
            // Per-clip voice-chain opt-in. Omit-at-default (absent => false), so projects
            // saved before it stay byte-identical.
            if (clip.isVoiceFxEnabled()) {
                clipJson.addProperty("voiceFx", true);
            }
            // AUD-1b: a video clip's / picture-in-picture's sound pan, channel choice and pan keys,
            // omitted at centre / Both / flat so older projects stay byte-identical.
            if (clip.getPan() != 0f) clipJson.addProperty("pan", clip.getPan());
            writePanShape(clipJson, clip);
            // AUD-1c: the clean-up copy of the clip's own sound (absent = none, so old projects stay identical).
            if (clip.getCleanSoundFile() != null) clipJson.addProperty("cleanSound", clip.getCleanSoundFile());
            if (clip.getParkedCleanSound() != null) clipJson.addProperty("parkedCleanSound", clip.getParkedCleanSound());
            if (clip.getCleanSoundKind() != null) clipJson.addProperty("cleanSoundKind", clip.getCleanSoundKind());
            // Audio effect cards (echo, reverb, ...), spine and PiP alike. Omit-when-empty, so a
            // project without them stays byte-identical. Same {"cards":[...],"nextSlot":N} shape
            // as the visual "fx" stack.
            if (clip.getAudioFx() != null && !clip.getAudioFx().isEmpty()) {
                clipJson.add("audioFx", clip.getAudioFx().toJson());
            }
            if (!"NORMAL".equals(clip.getOverlayBlendMode())) {
                clipJson.addProperty("overlayBlendMode", clip.getOverlayBlendMode());
            }
            // Same { property: [ {t,v,e}, ... ] } shape as overlay/sprite keyframes — and now
            // literally the same code as the mask keyframes on CompositingSpec, so the two
            // cannot drift apart (KeyframeCodec).
            JsonObject tracksJson = com.fadcam.ui.faditor.keyframe.KeyframeCodec
                    .toJson(clip.getOverlayTransform());
            if (tracksJson != null) clipJson.add("overlayTransform", tracksJson);
        }
        // Dual-stream pair link (spec §3) — applies to master clips too, so it lives
        // outside the overlay block. Omitted when null so unlinked clips stay byte-identical.
        if (clip.getLinkedClipId() != null) {
            clipJson.addProperty("linkedClipId", clip.getLinkedClipId());
        }
        // Several phones, one take (FLD-e). Omitted when null, like the link above.
        if (clip.getTakeId() != null) clipJson.addProperty("takeId", clip.getTakeId());
        // ── SPINE_TRANSFORM: where this clip's picture sits on the canvas ─────────────────
        //
        // OMIT-AT-DEFAULT, and the gate is hasSpineTransform() — "identity statics AND no
        // keyframes". Every one of the owner's existing projects is in exactly that state, so
        // this block writes NOTHING for them and their project.json is byte-identical to what
        // the previous build produced. It is also a single nested object rather than six loose
        // keys, so an older build reading a newer file skips one unknown member.
        if (clip.hasSpineTransform()) {
            JsonObject st = new JsonObject();
            st.addProperty("cx", clip.getSpineCenterX());
            st.addProperty("cy", clip.getSpineCenterY());
            st.addProperty("scale", clip.getSpineScale());
            st.addProperty("scaleX", clip.getSpineScaleX());
            st.addProperty("scaleY", clip.getSpineScaleY());
            st.addProperty("rotation", clip.getSpineRotationDeg());
            // Same { property: [ {t,v,e}, ... ] } shape as every other keyframe set in this
            // file, through the same codec — so easing and interpolation cannot drift.
            JsonObject keys = com.fadcam.ui.faditor.keyframe.KeyframeCodec
                    .toJson(clip.getSpineTransform());
            if (keys != null) st.add("keys", keys);
            clipJson.add("spineTransform", st);
        }
        if (clip.isRigidMotionBlurEnabled()) clipJson.addProperty("rigidMotionBlur", true);
        writeMotionBlurModes(clipJson, clip);
        writeRigidMotionShutter(clipJson, clip.getRigidMotionShutter());
        writeRigidMotionShutterKeys(clipJson, clip.getRigidMotionShutterKeys());
        return clipJson;
    }

    /** AUD-1 (E1) / AUD-1b: the channel choice and pan keys of a sound clip or a clip's sound; omitted when Both / flat. */
    private static void writePanShape(@NonNull JsonObject json, @NonNull com.fadcam.ui.faditor.model.AudioParams a) {
        if (a.getChannelMode() != com.fadcam.ui.faditor.model.PanShape.BOTH) json.addProperty("channelMode", a.getChannelMode());
        if (!a.hasPanKeys()) return;
        JsonArray pk = new JsonArray();
        for (java.util.Map.Entry<Long, Float> e : a.getPanKeys().entrySet()) {
            JsonArray one = new JsonArray();
            one.add(e.getKey());
            one.add(e.getValue());
            pk.add(one);
        }
        json.add("panKeys", pk);
    }

    /** Reads what {@link #writePanShape} wrote; unreadable keys leave the pan flat. */
    private static void readPanShape(@NonNull JsonObject json, @NonNull com.fadcam.ui.faditor.model.AudioParams a) {
        if (hasValue(json, "channelMode")) a.setChannelMode(json.get("channelMode").getAsInt());
        if (!hasValue(json, "panKeys")) return;
        try {
            java.util.Map<Long, Float> pk = new java.util.TreeMap<>();
            for (JsonElement el : json.getAsJsonArray("panKeys")) {
                JsonArray one = el.getAsJsonArray();
                pk.put(one.get(0).getAsLong(), one.get(1).getAsFloat());
            }
            a.setPanKeys(pk);
        } catch (RuntimeException badKeys) {
            com.fadcam.FLog.w(TAG, "panKeys unreadable; pan stays flat", badKeys);
        }
    }

    /**
     * Deserialize ONE clip object from project.json. Extracted VERBATIM from the
     * master-clips loop (M-COMP-2 refactor) so master clips and floating
     * {@code overlayClips} share a single deserializer — every {@code .has()}
     * guard and default is unchanged. The overlay-only fields at the end are
     * absent on master clips, so restoring them is a no-op there.
     */
    @NonNull
    /**
     * Optional-field guard: the key is present AND carries an actual value.
     *
     * <p>{@code JsonObject.has(k)} is true for an EXPLICIT {@code "k": null}, and every typed
     * accessor ({@code getAsString}, {@code getAsFloat}, …) throws on {@link com.google.gson
     * .JsonNull}. So the ubiquitous {@code if (o.has(k)) x.set(o.get(k).getAsFloat())} idiom is
     * one JSON literal away from an exception — and in the clip/audio/text deserializers that
     * exception escapes {@code deserialize()} entirely, so {@code load()} logs "file corrupt"
     * and silently serves {@code project.json.bak} instead. That is not a hypothetical: it was
     * reproduced on device for {@code layerId} (audit 1.3, commit 7a09eb6) — a fixture opened
     * under the title of its own older backup, with no error shown.
     *
     * <p>Swapping {@code o.has(k)} for {@code hasValue(o, k)} is a one-token change per site
     * that keeps every existing default and branch exactly as it was: an explicit null now
     * takes the same path as an absent key, which is the semantics the callers already assume.
     * Preferred over an {@code optString/optFloat} family precisely because it does not
     * restructure working code — the diff stays reviewable line by line.
     */
    private static boolean hasValue(@NonNull JsonObject o, @NonNull String key) {
        return o.has(key) && !o.get(key).isJsonNull();
    }

    /**
     * STU-7 §K.3: Off and Export only, each written only when true, so a project without them
     * stays byte-identical and an old file loads as "on, live".
     */
    private static void writeMotionBlurModes(JsonObject item,
            com.fadcam.ui.faditor.motion.MotionBlurItem source) {
        if (source.isMotionBlurOff()) item.addProperty("motionBlurOff", true);
        if (source.isMotionBlurExportOnly()) item.addProperty("motionBlurExportOnly", true);
    }

    /** Tolerant: absent or not a boolean = false. Read after "rigidMotionBlur": Off wins over it. */
    private static void readMotionBlurModes(JsonObject item,
            com.fadcam.ui.faditor.motion.MotionBlurItem target) {
        boolean off = trueFlag(item.get("motionBlurOff"));
        target.setMotionBlurOff(off);
        if (off) target.setRigidMotionBlurEnabled(false);
        target.setMotionBlurExportOnly(trueFlag(item.get("motionBlurExportOnly")));
    }

    private static boolean trueFlag(@Nullable JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    private static void writeRigidMotionShutter(JsonObject item, MotionShutter.Controls controls) {
        if (MotionShutter.Controls.NATURAL.equals(controls)) return;
        JsonObject shutter = new JsonObject();
        shutter.addProperty("angle", controls.angle());
        shutter.addProperty("timing", controls.timing().name());
        shutter.addProperty("phase", controls.customPhase());
        shutter.addProperty("mix", controls.mixPercent());
        // STU-7 §K.2: written only when not the camera default, so older files stay byte-identical.
        if (controls.fadePercent() != 0) shutter.addProperty("fade", controls.fadePercent());
        if (controls.look() != MotionShutter.Look.SMEAR) shutter.addProperty("look", controls.look().name());
        if (controls.copies() != 4) shutter.addProperty("copies", controls.copies());
        item.add("rigidMotionShutter", shutter);
    }

    /** STU-7 §K: Shutter and Mix keyframes, absolute timeline ms. Absent = no keys. */
    private static void writeRigidMotionShutterKeys(JsonObject item,
            com.fadcam.ui.faditor.motion.ShutterKeys keys) {
        if (keys == null || keys.isEmpty()) return;
        JsonObject out = new JsonObject();
        com.google.gson.JsonArray shutter = new com.google.gson.JsonArray();
        for (int i = 0; i < keys.shutterCount(); i++) {
            com.google.gson.JsonArray k = new com.google.gson.JsonArray();
            k.add(keys.shutterTimeMs(i));
            k.add(keys.shutterAngle(i));
            k.add(keys.shutterOpen(i));
            shutter.add(k);
        }
        com.google.gson.JsonArray mix = new com.google.gson.JsonArray();
        for (int i = 0; i < keys.mixCount(); i++) {
            com.google.gson.JsonArray k = new com.google.gson.JsonArray();
            k.add(keys.mixTimeMs(i));
            k.add(keys.mixValue(i));
            mix.add(k);
        }
        if (shutter.size() > 0) out.add("shutter", shutter);
        if (mix.size() > 0) out.add("mix", mix);
        item.add("rigidMotionShutterKeys", out);
    }

    private static com.fadcam.ui.faditor.motion.ShutterKeys readRigidMotionShutterKeys(JsonObject item) {
        JsonElement entry = item.get("rigidMotionShutterKeys");
        if (entry == null || !entry.isJsonObject()) return com.fadcam.ui.faditor.motion.ShutterKeys.EMPTY;
        JsonObject o = entry.getAsJsonObject();
        java.util.List<double[]> s = keyRows(o.get("shutter"), 3);
        java.util.List<double[]> m = keyRows(o.get("mix"), 2);
        long[] st = new long[s.size()]; double[] sa = new double[s.size()]; double[] so = new double[s.size()];
        for (int i = 0; i < s.size(); i++) { st[i] = (long) s.get(i)[0]; sa[i] = s.get(i)[1]; so[i] = s.get(i)[2]; }
        long[] mt = new long[m.size()]; double[] mv = new double[m.size()];
        for (int i = 0; i < m.size(); i++) { mt[i] = (long) m.get(i)[0]; mv[i] = m.get(i)[1]; }
        return com.fadcam.ui.faditor.motion.ShutterKeys.of(st, sa, so, mt, mv);
    }

    /** Rows of {@code width} numbers; a malformed row is skipped, never fatal. */
    private static java.util.List<double[]> keyRows(JsonElement e, int width) {
        java.util.List<double[]> rows = new java.util.ArrayList<>();
        if (e == null || !e.isJsonArray()) return rows;
        for (JsonElement r : e.getAsJsonArray()) {
            if (!r.isJsonArray() || r.getAsJsonArray().size() < width) continue;
            double[] row = new double[width];
            boolean ok = true;
            for (int i = 0; i < width; i++) {
                JsonElement v = r.getAsJsonArray().get(i);
                if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) { ok = false; break; }
                row[i] = v.getAsDouble();
                if (!Double.isFinite(row[i])) { ok = false; break; }
            }
            if (ok) rows.add(row);
        }
        return rows;
    }

    private static MotionShutter.Controls readRigidMotionShutter(JsonObject item) {
        JsonElement entry = item.get("rigidMotionShutter");
        if (entry == null || !entry.isJsonObject()) return MotionShutter.Controls.NATURAL;
        JsonObject shutter = entry.getAsJsonObject();
        JsonElement timingValue = shutter.get("timing");
        MotionShutter.Timing timing = MotionShutter.Timing.CENTERED;
        if (timingValue != null && timingValue.isJsonPrimitive()
                && timingValue.getAsJsonPrimitive().isString()) {
            try {
                timing = MotionShutter.Timing.valueOf(timingValue.getAsString());
            } catch (IllegalArgumentException ignored) {
                // An older editor may encounter a timing mode from a newer project.
            }
        }
        MotionShutter.Look look = MotionShutter.Look.SMEAR;
        JsonElement lookValue = shutter.get("look");
        if (lookValue != null && lookValue.isJsonPrimitive() && lookValue.getAsJsonPrimitive().isString()) {
            try {
                look = MotionShutter.Look.valueOf(lookValue.getAsString());
            } catch (IllegalArgumentException ignored) {
                // A look from a newer editor: keep the camera's smear.
            }
        }
        return new MotionShutter.Controls(
                readShutterNumber(shutter, "angle", 180, 0, MotionShutter.MAX_TRAIL_ANGLE), timing,
                readShutterNumber(shutter, "phase", 0), readShutterNumber(shutter, "mix", 100),
                readShutterNumber(shutter, "fade", 0, 0, 100), look,
                readShutterNumber(shutter, "copies", 4, 2, 7));
    }

    private static int readShutterNumber(JsonObject shutter, String field, int fallback) {
        return readShutterNumber(shutter, field, fallback, -720, 720);
    }

    private static int readShutterNumber(JsonObject shutter, String field, int fallback, int min, int max) {
        JsonElement entry = shutter.get(field);
        if (entry == null || !entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isNumber()) return fallback;
        double value = entry.getAsDouble();
        return Double.isFinite(value) ? (int) Math.max(min, Math.min(max, Math.round(value))) : fallback;
    }

    private Clip deserializeClipObject(@NonNull File projectDir, @NonNull JsonObject clipObj) {
        String clipId = clipObj.get("id").getAsString();
        Uri sourceUri = fromStorageUri(projectDir, clipObj.get("sourceUri").getAsString());
        long inPointMs = clipObj.get("inPointMs").getAsLong();
        long outPointMs = clipObj.get("outPointMs").getAsLong();
        long sourceDurationMs = clipObj.get("sourceDurationMs").getAsLong();
        float speed = hasValue(clipObj, "speedMultiplier")
                ? clipObj.get("speedMultiplier").getAsFloat() : 1.0f;
        boolean audioMuted = hasValue(clipObj, "audioMuted")
                && clipObj.get("audioMuted").getAsBoolean();
        float volumeLevel = hasValue(clipObj, "volumeLevel")
                ? clipObj.get("volumeLevel").getAsFloat() : 1.0f;
        int rotationDeg = hasValue(clipObj, "rotationDegrees")
                ? clipObj.get("rotationDegrees").getAsInt() : 0;
        boolean flipH = hasValue(clipObj, "flipHorizontal")
                && clipObj.get("flipHorizontal").getAsBoolean();
        boolean flipV = hasValue(clipObj, "flipVertical")
                && clipObj.get("flipVertical").getAsBoolean();
        String crop = hasValue(clipObj, "cropPreset")
                ? clipObj.get("cropPreset").getAsString() : "none";
        float cropL = hasValue(clipObj, "cropLeft")
                ? clipObj.get("cropLeft").getAsFloat() : 0f;
        float cropT = hasValue(clipObj, "cropTop")
                ? clipObj.get("cropTop").getAsFloat() : 0f;
        float cropR = hasValue(clipObj, "cropRight")
                ? clipObj.get("cropRight").getAsFloat() : 1f;
        float cropB = hasValue(clipObj, "cropBottom")
                ? clipObj.get("cropBottom").getAsFloat() : 1f;

        Clip clip = new Clip(clipId, sourceUri,
                inPointMs, outPointMs, sourceDurationMs,
                speed, audioMuted, volumeLevel,
                rotationDeg, flipH, flipV, crop,
                cropL, cropT, cropR, cropB);
        if (hasValue(clipObj, "imageClip")) {
            clip.setImageClip(clipObj.get("imageClip").getAsBoolean());
        }
        // STU-5c (code review D11): a saved end past the film's real length (an older save, a source that turned out
        // shorter) played that extra stretch in the editor while the export cut the clip at the film's end, so
        // everything after it ran early in the file. Hold the end to the film here, exactly as the export does.
        if (!clip.isImageClip() && sourceDurationMs > 0 && outPointMs > sourceDurationMs) {
            clip.setOutPointMs(sourceDurationMs);
        }
        // FADE_KNOBS §2.5 (tolerant, absent = 0)
        if (hasValue(clipObj, "masterFadeInMs")) clip.setMasterFadeInMs(clipObj.get("masterFadeInMs").getAsLong());
        if (hasValue(clipObj, "masterFadeOutMs")) clip.setMasterFadeOutMs(clipObj.get("masterFadeOutMs").getAsLong());
        if (hasValue(clipObj, "removedSpans")) {
            JsonArray spans = clipObj.getAsJsonArray("removedSpans");
            java.util.List<long[]> list = new java.util.ArrayList<>();
            for (int s = 0; s < spans.size(); s++) {
                JsonArray pair = spans.get(s).getAsJsonArray();
                list.add(new long[]{pair.get(0).getAsLong(),
                        pair.get(1).getAsLong()});
            }
            clip.setRemovedSpans(list);
        }
        // New format: list of named transcript versions.
        if (hasValue(clipObj, "transcripts")) {
            JsonArray versionsArr = clipObj.getAsJsonArray("transcripts");
            for (int v = 0; v < versionsArr.size(); v++) {
                JsonObject vj = versionsArr.get(v).getAsJsonObject();
                com.fadcam.ui.faditor.transcript.Transcript tr =
                        parseWordsArray(vj.getAsJsonArray("words"));
                // D4/D5 — tolerant presence, same discipline as other transcript fields
                if (hasValue(vj, "chapters") && vj.get("chapters").isJsonObject()) {
                    com.google.gson.JsonObject ch = vj.getAsJsonObject("chapters");
                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : ch.entrySet()) {
                        try { int k = Integer.parseInt(e.getKey()); if (e.getValue().isJsonPrimitive()) tr.chapterTitles.put(k, e.getValue().getAsString()); } catch (Exception ignored) {}
                    }
                }
                if (hasValue(vj, "speakers") && vj.get("speakers").isJsonObject()) {
                    com.google.gson.JsonObject sp = vj.getAsJsonObject("speakers");
                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : sp.entrySet()) {
                        try { int k = Integer.parseInt(e.getKey()); if (e.getValue().isJsonPrimitive()) tr.paragraphSpeakers.put(k, e.getValue().getAsString()); } catch (Exception ignored) {}
                    }
                }
                String id = vj.has("id") ? vj.get("id").getAsString()
                        : java.util.UUID.randomUUID().toString();
                String label = hasValue(vj, "label") ? vj.get("label").getAsString()
                        : "Transcript";
                String engine = hasValue(vj, "engine") ? vj.get("engine").getAsString()
                        : "vosk";
                clip.addTranscript(
                        new com.fadcam.ui.faditor.transcript.NamedTranscript(
                                id, label, engine, tr));
            }
            if (hasValue(clipObj, "activeTranscript")) {
                clip.setActiveTranscriptIndex(
                        clipObj.get("activeTranscript").getAsInt());
            }
        } else if (hasValue(clipObj, "transcript")) {
            // Back-compat: a single un-named transcript.
            com.fadcam.ui.faditor.transcript.Transcript tr =
                    parseWordsArray(clipObj.getAsJsonArray("transcript"));
            clip.addTranscript(
                    new com.fadcam.ui.faditor.transcript.NamedTranscript(
                            "Transcript", "vosk", tr));
        }
        if (hasValue(clipObj, "displayName")) {
            clip.setDisplayName(clipObj.get("displayName").getAsString());
        }
        if (hasValue(clipObj, "name")) {
            clip.setName(clipObj.get("name").getAsString());
        }
        if (hasValue(clipObj, "captionsEnabled")) {
            clip.setCaptionsEnabled(
                    clipObj.get("captionsEnabled").getAsBoolean());
        }
        if (hasValue(clipObj, "captionStyleId")) {
            clip.setCaptionStyleId(
                    clipObj.get("captionStyleId").getAsString());
        }
        if (hasValue(clipObj, "captionCenterX") && hasValue(clipObj, "captionCenterY")) {
            clip.setCaptionCenter(
                    clipObj.get("captionCenterX").getAsFloat(),
                    clipObj.get("captionCenterY").getAsFloat());
        }
        if (hasValue(clipObj, "captionSizeFraction")) {
            clip.setCaptionSizeFraction(
                    clipObj.get("captionSizeFraction").getAsFloat());
        }
        // SPEC_20260829_CAPTION_LAYERS: caption bindings — if present, use them; else synthesize from legacy.
        if (hasValue(clipObj, "captionBindings")) {
            JsonArray arr = clipObj.getAsJsonArray("captionBindings");
            java.util.List<Clip.CaptionBinding> bindings = new java.util.ArrayList<>();
            for (int i = 0; i < arr.size() && bindings.size() < Clip.MAX_CAPTION_BINDINGS; i++) {
                JsonObject bj = arr.get(i).getAsJsonObject();
                Clip.CaptionBinding b = new Clip.CaptionBinding();
                if (hasValue(bj, "transcriptId")) b.transcriptId = bj.get("transcriptId").getAsString();
                if (hasValue(bj, "styleId")) b.styleId = bj.get("styleId").getAsString();
                if (hasValue(bj, "enabled")) b.enabled = bj.get("enabled").getAsBoolean();
                if (hasValue(bj, "centerX")) b.centerX = bj.get("centerX").getAsFloat();
                if (hasValue(bj, "centerY")) b.centerY = bj.get("centerY").getAsFloat();
                if (hasValue(bj, "sizeFraction")) b.sizeFraction = bj.get("sizeFraction").getAsFloat();
                if (hasValue(bj, "label")) b.label = bj.get("label").getAsString();
                if (hasValue(bj, "fadeInMs")) b.fadeInMs = bj.get("fadeInMs").getAsLong();
                if (hasValue(bj, "fadeOutMs")) b.fadeOutMs = bj.get("fadeOutMs").getAsLong();
                if (hasValue(bj, "boxW")) b.boxWidthFraction = bj.get("boxW").getAsFloat();
                if (hasValue(bj, "anchor")) b.anchor = bj.get("anchor").getAsInt();
                if (hasValue(bj, "justify")) b.justify = bj.get("justify").getAsInt();
                bindings.add(b);
            }
            clip.setCaptionBindings(bindings);
        } else {
            int ai = clip.getActiveTranscriptIndex();
            java.util.List<com.fadcam.ui.faditor.transcript.NamedTranscript> tlist = clip.getTranscripts();
            if (ai >= 0 && ai < tlist.size()) {
                String tid = tlist.get(ai).id;
                String sid = hasValue(clipObj, "captionStyleId") ? clipObj.get("captionStyleId").getAsString() : "pop";
                boolean en = hasValue(clipObj, "captionsEnabled") && clipObj.get("captionsEnabled").getAsBoolean();
                float cx = hasValue(clipObj, "captionCenterX") ? clipObj.get("captionCenterX").getAsFloat() : 0.5f;
                float cy = hasValue(clipObj, "captionCenterY") ? clipObj.get("captionCenterY").getAsFloat() : 0.82f;
                float sz = hasValue(clipObj, "captionSizeFraction") ? clipObj.get("captionSizeFraction").getAsFloat() : 0.06f;
                Clip.CaptionBinding synth = new Clip.CaptionBinding(tid, sid, en, cx, cy, sz, "Captions");
                java.util.List<Clip.CaptionBinding> one = new java.util.ArrayList<>();
                one.add(synth);
                clip.setCaptionBindings(one);
            }
        }
        // Caption text animation. Guarded reads, so a project written before the feature keeps
        // the model defaults ("NONE"/"WORD"/0/0) — which are the off state, so it renders
        // exactly as it always did.
        if (hasValue(clipObj, "captionAnimPreset")) {
            clip.setCaptionAnimPreset(clipObj.get("captionAnimPreset").getAsString());
        }
        if (hasValue(clipObj, "captionAnimGranularity")) {
            clip.setCaptionAnimGranularity(clipObj.get("captionAnimGranularity").getAsString());
        }
        // Both zones through the one setter, which clamps each to [0, 0.5].
        //
        // The older keys "captionAnimInMs"/"captionAnimOutMs" are deliberately READ AND IGNORED.
        // They held a source-ms duration; the model is now a fraction of each caption LINE, and
        // there is no honest conversion — the ms value would have to be divided by the length of
        // a line that varies phrase to phrase, so any migration would pick one phrase's length
        // and be wrong for every other. Nothing is lost: those keys only ever existed in the
        // 2026-07-29 sandbox build and were never shipped to a real project, so the worst case is
        // that a sandbox clip's animation returns to its default "off" and is set again in one
        // tap. Documented here rather than silently dropped so the absence is a decision.
        if (hasValue(clipObj, "captionAnimInPct") || hasValue(clipObj, "captionAnimOutPct")) {
            clip.setCaptionAnimZones(
                    hasValue(clipObj, "captionAnimInPct")
                            ? clipObj.get("captionAnimInPct").getAsFloat() : 0f,
                    hasValue(clipObj, "captionAnimOutPct")
                            ? clipObj.get("captionAnimOutPct").getAsFloat() : 0f);
        }
        // Audio ducking and punch-in zoom (schema v2)
        if (hasValue(clipObj, "zoomLevel")) {
            clip.setZoomLevel(clipObj.get("zoomLevel").getAsFloat());
            float zcx = hasValue(clipObj, "zoomCenterX")
                    ? clipObj.get("zoomCenterX").getAsFloat() : 0.5f;
            float zcy = hasValue(clipObj, "zoomCenterY")
                    ? clipObj.get("zoomCenterY").getAsFloat() : 0.5f;
            clip.setZoomCenter(zcx, zcy);
        }
        // Loop / ping-pong (schema v6+)
        if (hasValue(clipObj, "loopMode")) {
            clip.setLoopMode(clipObj.get("loopMode").getAsInt());
            clip.setLoopBeforeMs(hasValue(clipObj, "loopBeforeMs")
                    ? clipObj.get("loopBeforeMs").getAsLong() : 0);
            clip.setLoopAfterMs(hasValue(clipObj, "loopAfterMs")
                    ? clipObj.get("loopAfterMs").getAsLong() : 0);
        }
        if (hasValue(clipObj, "pitchCompensation")) {
            clip.setPitchCompensationEnabled(clipObj.get("pitchCompensation").getAsBoolean());
        }
        if (hasValue(clipObj, "opacityKeyframes")) {
            JsonArray kfArr = clipObj.getAsJsonArray("opacityKeyframes");
            java.util.ArrayList<com.fadcam.ui.faditor.model.Clip.OpacityKeyframe> kfs =
                    new java.util.ArrayList<>();
            for (int k = 0; k < kfArr.size(); k++) {
                JsonObject kf = kfArr.get(k).getAsJsonObject();
                kfs.add(new com.fadcam.ui.faditor.model.Clip.OpacityKeyframe(
                        kf.get("t").getAsLong(),
                        kf.get("o").getAsFloat()));
            }
            clip.setOpacityKeyframes(kfs);
        }
        if (hasValue(clipObj, "volumeKeyframes")) {
            JsonArray kfArr = clipObj.getAsJsonArray("volumeKeyframes");
            java.util.ArrayList<com.fadcam.ui.faditor.model.Clip.VolumeKeyframe> kfs =
                    new java.util.ArrayList<>();
            for (int k = 0; k < kfArr.size(); k++) {
                JsonObject kf = kfArr.get(k).getAsJsonObject();
                kfs.add(new com.fadcam.ui.faditor.model.Clip.VolumeKeyframe(
                        kf.get("t").getAsLong(),
                        kf.get("v").getAsFloat()));
            }
            clip.setVolumeKeyframes(kfs);
        }
        if (hasValue(clipObj, "captionStyleKeyframes")) {
            JsonArray kfArr = clipObj.getAsJsonArray("captionStyleKeyframes");
            java.util.ArrayList<com.fadcam.ui.faditor.model.Clip.CaptionStyleKeyframe> kfs =
                    new java.util.ArrayList<>();
            for (int k = 0; k < kfArr.size(); k++) {
                JsonObject kf = kfArr.get(k).getAsJsonObject();
                kfs.add(new com.fadcam.ui.faditor.model.Clip.CaptionStyleKeyframe(
                        kf.get("t").getAsLong(),
                        kf.get("s").getAsString()));
            }
            clip.getCaptionStyleKeyframes().addAll(kfs);
        }
        if (hasValue(clipObj, "effectStack")) {
            deserializeEffectStack(clip.getEffectStack(),
                    clipObj.getAsJsonObject("effectStack"));
        }
        if (hasValue(clipObj, "generatedSource")) {
            clip.setGeneratedSource(deserializeGeneratedSource(
                    clipObj.getAsJsonObject("generatedSource")));
            // Slides are freely stretchable (the animation time-remaps to the
            // clip window), so their trim ceiling is a constant, not the
            // authored length. Widen legacy slides saved before stretch landed.
            if (clip.getGeneratedSource() != null
                    && !clip.getGeneratedSource().isOverlay()
                    && clip.getSourceDurationMs()
                            < com.fadcam.ui.faditor.slides.SlideContract.SLIDE_MAX_DURATION_MS) {
                clip.setSourceDurationMs(
                        com.fadcam.ui.faditor.slides.SlideContract.SLIDE_MAX_DURATION_MS);
            }
        }
        // Per-item compositing spec — restored for masters AND overlays (the
        // serializer writes it at clip level, outside the layerId block).
        if (hasValue(clipObj, "fx")) {
            try {
                clip.setFx(com.fadcam.ui.faditor.fx.FxStack.fromJson(
                        clipObj.getAsJsonObject("fx")));
            } catch (Exception ignored) {
                // Tolerant read: a malformed stack costs the EFFECTS, never the clip.
            }
        }
        if (hasValue(clipObj, "compositing")) {
            clip.setCompositing(com.fadcam.ui.faditor.model.CompositingSpec
                    .fromJson(clipObj.getAsJsonObject("compositing")));
        }
        // SPEC ZB — corner pin, TOLERANT, and that is the whole contract: an absent key
        // is zero and zero is undistorted, so every project written before a clip could bend
        // loads and renders exactly as it always did. Nothing here can fail on old JSON
        // because nothing here is required. The reverse holds too: a build that predates
        // this sheet never reads these keys (unknown members are simply never queried) and
        // its reader already dropped a "mesh" member on a Clip on purpose — so a warped
        // clip saved by this build loads there with the clip intact, minus the bend.
        for (int pc = 0; pc < 4; pc++) {
            for (int pa = 0; pa < 2; pa++) {
                String pk = com.fadcam.ui.faditor.model.CornerPin.jsonKeyFor(pc, pa);
                if (hasValue(clipObj, pk)) {
                    clip.setCornerPin(pc, pa, clipObj.get(pk).getAsFloat());
                }
            }
        }
        // The bend, same tolerance: a mesh that cannot be parsed costs the bend and never
        // the clip (MeshWarpSpec.fromJson already enforces per-pose tolerance; null = drop).
        if (hasValue(clipObj, "mesh")) {
            try {
                com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec ms =
                        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec.fromJson(
                                clipObj.getAsJsonObject("mesh"));
                if (ms != null) clip.setMesh(ms);
            } catch (Exception ignored) {
                // Tolerant: lose the bend, keep the clip.
            }
        }
        // P010 stage 2: the pin rig, same tolerance (lose the rig, keep the clip).
        if (hasValue(clipObj, "puppet")) {
            try {
                if (clipObj.get("puppet").isJsonObject()) {
                    com.fadcam.ui.faditor.puppet.PuppetRig pr =
                            com.fadcam.ui.faditor.puppet.PuppetRigJson.fromJson(
                                    clipObj.getAsJsonObject("puppet"));
                    if (pr != null) clip.setPuppet(pr);
                }
            } catch (Exception ignored) {
                // Tolerant: lose the rig, keep the clip.
            }
        }
        // ── Floating overlay-video fields (M-COMP-2) — absent on master clips. ──
        if (hasValue(clipObj, "overlayAudioEnabled")) {
            clip.setOverlayAudioEnabled(clipObj.get("overlayAudioEnabled").getAsBoolean());
        }
        // Per-clip voice-chain opt-in — tolerant absence = false.
        if (hasValue(clipObj, "voiceFx")) {
            clip.setVoiceFxEnabled(clipObj.get("voiceFx").getAsBoolean());
        }
        // AUD-1b: sound pan, channel choice and pan keys (absent = centre, Both, flat).
        if (hasValue(clipObj, "pan")) clip.setPan(clipObj.get("pan").getAsFloat());
        readPanShape(clipObj, clip);
        if (hasValue(clipObj, "cleanSound")) clip.setCleanSoundFile(clipObj.get("cleanSound").getAsString());
        if (hasValue(clipObj, "parkedCleanSound")) clip.setParkedCleanSound(clipObj.get("parkedCleanSound").getAsString());
        if (hasValue(clipObj, "cleanSoundKind")) clip.setCleanSoundKind(clipObj.get("cleanSoundKind").getAsString());
        if (hasValue(clipObj, "audioFx") && clipObj.get("audioFx").isJsonObject()) {
            com.fadcam.ui.faditor.audio.fx.AudioFxStack afx =
                    com.fadcam.ui.faditor.audio.fx.AudioFxStack.fromJson(
                            clipObj.getAsJsonObject("audioFx"));
            if (!afx.isEmpty()) clip.setAudioFx(afx);
        }
        // Audit 1.3: `.has()` alone is not an optional-field guard — an EXPLICIT
        // `"layerId": null` satisfies it and then JsonNull.getAsString() throws. Here that
        // exception escapes deserialize() entirely and load() catches it as "file corrupt",
        // silently falling back to project.json.bak — i.e. the user loses whatever the last
        // save contained, with no error. `null` means "no layer" (a master clip), which is
        // exactly what skipping this block gives. Same idiom already used for linkedClipId
        // below and customStyleJson.
        if (hasValue(clipObj, "layerId")) {
            clip.setLayerId(clipObj.get("layerId").getAsString());
            if (hasValue(clipObj, "overlayStartMs")) {
                clip.setOverlayStartMs(clipObj.get("overlayStartMs").getAsLong());
            }
        }
        // ⚠ blend mode and the transform envelope are read OUTSIDE the layerId gate, mirroring
        // the writer. Gating the READ as well would make the widened writer pointless: a clip
        // promoted to the spine would persist its transform and then silently fail to load it
        // back, which is the same data loss one save later. (Adversarial review 2026-08-03.)
        {
            if (hasValue(clipObj, "overlayBlendMode")) {
                clip.setOverlayBlendMode(clipObj.get("overlayBlendMode").getAsString());
            }
            if (hasValue(clipObj, "overlayTransform")) {
                com.fadcam.ui.faditor.keyframe.KeyframeSet ks =
                        com.fadcam.ui.faditor.keyframe.KeyframeCodec.fromJson(
                                clipObj.getAsJsonObject("overlayTransform"));
                if (ks != null) clip.setOverlayTransform(ks);
            }
        }
        // Dual-stream pair link (spec §3) — master or overlay clip; absent = unlinked.
        if (hasValue(clipObj, "linkedClipId")) {
            clip.setLinkedClipId(clipObj.get("linkedClipId").getAsString());
        }
        if (hasValue(clipObj, "takeId")) clip.setTakeId(clipObj.get("takeId").getAsString());
        // ── SPINE_TRANSFORM (tolerant: ABSENT = today's exact fit-centre) ─────────────────
        //
        // Every member is optional and every default is the identity the Clip is constructed
        // with, so a file written by any previous build — all of the owner's ~19 projects —
        // loads to a clip whose pose is byte-for-byte the fit-centre it has always had, and
        // both renderers then skip their pass on isIdentity(). A half-written or hand-edited
        // object degrades one field at a time rather than failing the load.
        if (hasValue(clipObj, "spineTransform")
                && clipObj.get("spineTransform").isJsonObject()) {
            JsonObject st = clipObj.getAsJsonObject("spineTransform");
            float cx = hasValue(st, "cx") ? st.get("cx").getAsFloat() : 0.5f;
            float cy = hasValue(st, "cy") ? st.get("cy").getAsFloat() : 0.5f;
            clip.setSpineCenter(cx, cy);
            if (hasValue(st, "scale")) clip.setSpineScale(st.get("scale").getAsFloat());
            float sx = hasValue(st, "scaleX") ? st.get("scaleX").getAsFloat() : 1f;
            float sy = hasValue(st, "scaleY") ? st.get("scaleY").getAsFloat() : 1f;
            clip.setSpineScaleXY(sx, sy);
            if (hasValue(st, "rotation")) {
                clip.setSpineRotationDeg(st.get("rotation").getAsFloat());
            }
            if (hasValue(st, "keys") && st.get("keys").isJsonObject()) {
                com.fadcam.ui.faditor.keyframe.KeyframeSet ks =
                        com.fadcam.ui.faditor.keyframe.KeyframeCodec.fromJson(
                                st.getAsJsonObject("keys"));
                if (ks != null) clip.setSpineTransform(ks);
            }
        }
        JsonElement rigidMotionBlur = clipObj.get("rigidMotionBlur");
        if (rigidMotionBlur != null && rigidMotionBlur.isJsonPrimitive()
                && rigidMotionBlur.getAsJsonPrimitive().isBoolean()) {
            clip.setRigidMotionBlurEnabled(rigidMotionBlur.getAsBoolean());
        }
        readMotionBlurModes(clipObj, clip);
        clip.setRigidMotionShutter(readRigidMotionShutter(clipObj));
        clip.setRigidMotionShutterKeys(readRigidMotionShutterKeys(clipObj));
        // §4.5 per-object eye/lock (tolerant: absent = false).
        if (hasValue(clipObj, "objHidden")) clip.setHiddenObject(clipObj.get("objHidden").getAsBoolean());
        if (hasValue(clipObj, "objLocked")) clip.setLockedObject(clipObj.get("objLocked").getAsBoolean());
        if (hasValue(clipObj, "objPassThrough")) {
            clip.setPassThrough(clipObj.get("objPassThrough").getAsBoolean());
        }
        // ── Legacy grade → FX cards (one-way, one-time). ──────────────────────────────────────
        //
        // LAST in this method, and that placement is load-bearing twice over: it must run AFTER
        // "effectStack" (the values), AFTER "fx" (the stack the cards are inserted into), and
        // AFTER "layerId" (the gate below).
        //
        // SPINE CLIPS ONLY. The legacy stack is only ever rendered for a spine clip —
        // ExportManager.assembleClipVideoEffects and FxLivePreviewController.gradeOf are its two
        // readers, and both run per spine segment. An FxStack on an OVERLAY clip, by contrast,
        // renders in both preview and export today. So migrating an overlay clip that carries a
        // stale EffectStack (one promoted off the spine, say) would make a grade that has been
        // invisible for months suddenly appear — a look change, which is the one thing this
        // migration must never cause. Promote it back to the spine and it migrates then.
        //
        // The hasGrade() pre-check is what keeps getOrCreateFx() from minting an empty FxStack on
        // every clip in every project ever written. It would still serialize away to nothing —
        // the "fx" gate is isEmpty() — but an object that exists is an object the FX panel can
        // bind to, and there is no reason to create thousands of them to migrate nothing.
        if (clip.getLayerId() == null && clip.getEffectStack().hasGrade()) {
            com.fadcam.ui.faditor.fx.FxGradeMigration.migrate(
                    clip.getEffectStack(), clip.getOrCreateFx());
        }
        return clip;
    }

    private static void serializeEffectStack(JsonObject clipJson,
                                             com.fadcam.ui.faditor.effects.EffectStack stack) {
        // isActive() alone is no longer the whole question: a MIGRATED stack reports inactive (its
        // grade is painted by FX cards now) but its ten floats are still the only record of what
        // the user dialled, and dropping them here would delete that record on the next autosave.
        // An untouched stack is still skipped, so every project that never used the Filters sheet
        // re-saves byte for byte.
        if (stack == null || (!stack.isActive() && !stack.isFxMigrated())) return;
        JsonObject fx = new JsonObject();
        fx.addProperty("exposure", stack.getExposure());
        fx.addProperty("contrast", stack.getContrast());
        fx.addProperty("saturation", stack.getSaturation());
        fx.addProperty("temperature", stack.getTemperature());
        fx.addProperty("tint", stack.getTint());
        fx.addProperty("highlights", stack.getHighlights());
        fx.addProperty("shadows", stack.getShadows());
        fx.addProperty("fade", stack.getFade());
        fx.addProperty("vignette", stack.getVignette());
        fx.addProperty("grain", stack.getGrain());
        fx.addProperty("lutEnabled", stack.isLutEnabled());
        if (stack.getLutId() != null) fx.addProperty("lutId", stack.getLutId());
        if (stack.getLutIntensity() < 0.999f) {
            fx.addProperty("lutIntensity", stack.getLutIntensity());
        }
        // THE IDEMPOTENCY LATCH. Written only for a stack that has actually been converted, so a
        // pre-migration file is unchanged; read back below, which is what makes load → save →
        // load stop at FxGradeMigration's early return instead of stacking a second copy.
        if (stack.isFxMigrated()) fx.addProperty("fxMigrated", true);
        clipJson.add("effectStack", fx);
    }

    private static void deserializeEffectStack(
            com.fadcam.ui.faditor.effects.EffectStack stack, JsonObject fx) {
        if (hasValue(fx, "exposure")) stack.setExposure(fx.get("exposure").getAsFloat());
        if (hasValue(fx, "contrast")) stack.setContrast(fx.get("contrast").getAsFloat());
        if (hasValue(fx, "saturation")) stack.setSaturation(fx.get("saturation").getAsFloat());
        if (hasValue(fx, "temperature")) stack.setTemperature(fx.get("temperature").getAsFloat());
        if (hasValue(fx, "tint")) stack.setTint(fx.get("tint").getAsFloat());
        if (hasValue(fx, "highlights")) stack.setHighlights(fx.get("highlights").getAsFloat());
        if (hasValue(fx, "shadows")) stack.setShadows(fx.get("shadows").getAsFloat());
        if (hasValue(fx, "fade")) stack.setFade(fx.get("fade").getAsFloat());
        if (hasValue(fx, "vignette")) stack.setVignette(fx.get("vignette").getAsFloat());
        if (hasValue(fx, "grain")) stack.setGrain(fx.get("grain").getAsFloat());
        if (hasValue(fx, "lutEnabled")) stack.setLutEnabled(fx.get("lutEnabled").getAsBoolean());
        if (hasValue(fx, "lutId")) stack.setLutId(fx.get("lutId").getAsString());
        if (hasValue(fx, "lutIntensity")) stack.setLutIntensity(fx.get("lutIntensity").getAsFloat());
        // Absent = never migrated, which is exactly right for every file written before this.
        if (hasValue(fx, "fxMigrated")) stack.setFxMigrated(fx.get("fxMigrated").getAsBoolean());
    }

    /**
     * Custom serializer for FaditorProject (flattens nested objects).
     */
    /**
     * Whether pooling transcripts would actually save anything for {@code src}: true when some
     * {@link com.fadcam.ui.faditor.transcript.NamedTranscript} INSTANCE is carried by more than
     * one owner (clip, overlay clip or audio clip). That is precisely the duplication the pool
     * removes.
     *
     * <p>Deliberately identity-based. Two forks that share an id are not a saving — they get
     * separate pool entries — and a project with one transcript on one clip would gain nothing
     * but a schema bump locking older builds out of a file they read perfectly well. Same
     * "stamp only what the project genuinely needs" discipline as the rest of this serializer.</p>
     */
    private static boolean poolingWouldPay(@Nullable FaditorProject src) {
        if (src == null || src.getTimeline() == null) return false;
        java.util.Set<com.fadcam.ui.faditor.transcript.NamedTranscript> seen =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        com.fadcam.ui.faditor.model.Timeline tl = src.getTimeline();
        for (Clip c : tl.getClips()) {
            if (c != null && anyTranscriptRepeat(c.getTranscripts(), seen)) return true;
        }
        for (Clip c : tl.getOverlayClips()) {
            if (c != null && anyTranscriptRepeat(c.getTranscripts(), seen)) return true;
        }
        for (AudioClip a : tl.getAudioClips()) {
            if (a != null && anyTranscriptRepeat(a.getTranscripts(), seen)) return true;
        }
        return false;
    }

    /** True as soon as one of {@code list}'s instances has already been seen. */
    private static boolean anyTranscriptRepeat(
            @Nullable java.util.List<com.fadcam.ui.faditor.transcript.NamedTranscript> list,
            @NonNull java.util.Set<com.fadcam.ui.faditor.transcript.NamedTranscript> seen) {
        if (list == null) return false;
        for (com.fadcam.ui.faditor.transcript.NamedTranscript nt : list) {
            if (nt != null && !seen.add(nt)) return true;
        }
        return false;
    }

    private class ProjectSerializer implements JsonSerializer<FaditorProject> {
        @Override
        public JsonElement serialize(FaditorProject src, Type typeOfSrc,
                                     JsonSerializationContext context) {
            File projectDir = getProjectDir(src.getId());
            JsonObject json = new JsonObject();
            // Dual-write schema stamp (PLAN §4.1(1)): stamp only the version the
            // project GENUINELY needs, so older builds keep opening sprite-free /
            // layer-free projects losslessly. v10 = avatar rigs, v9 = sprites
            // (PLAN_SPRITE_ANIMATION S1), v8 = layer features, else 7. All newer blocks
            // are written additively either way (old builds ignore unknown fields).
            // Each is a LITERAL, not SCHEMA_VERSION: it names the version that first
            // understood the feature, so a later unrelated bump must not drag it along
            // (that would lock old builds out of files they can read perfectly well).
            boolean usesRigs = !src.getAvatarRigs().isEmpty();
            boolean usesSprites = !src.getTimeline().getSpriteOverlays().isEmpty()
                    || !src.getSpriteSheets().isEmpty();
            int stampedVersion = usesRigs ? 10
                    : usesSprites ? 9
                    : usesLayerFeatures(src) ? 8 : 7;
            // Audit 1.2: a lane KIND an older build cannot represent is its own floor on
            // the stamp. usesLayerFeatures() above already returns true for any
            // LayerTrackDef, but v8 is not enough — a v10 build's downgrade guard fires
            // only on on-disk > running, so v8 sails straight past it, TrackKind.fromName
            // coerces LAYER to VIDEO, and the next autosave writes that coercion back,
            // permanently changing the lane's band position and therefore its paint order.
            // Raising the stamp is what makes that build refuse the file instead.
            for (com.fadcam.ui.faditor.layers.LayerTrackDef def
                    : src.getTimeline().getExtraLayerTracks()) {
                stampedVersion = Math.max(stampedVersion, def.getKind().minSchemaVersion());
            }
            // v12 — transcript pool. The ONE non-additive block here: a pooled file has no
            // per-clip "transcripts" at all, so an older build would read the project with
            // its transcripts missing and autosave that back. Raising the stamp is what makes
            // that build refuse the file instead. Pooling is therefore switched on only when
            // it actually pays (some transcript instance is on more than one owner) — an
            // un-duplicated project keeps the inline shape AND its old stamp, so it stays
            // openable by older builds and its JSON stays byte-identical.
            // v13 — multi-shape masks (SPEC_ADJUSTMENT_LAYERS_FX M0). Non-additive for the two
            // reasons CompositingSpec.needsSchema13 documents: an old build reads an INTERSECT
            // shape as plain additive and reads no explicit slot at all, then autosaves that
            // back — turning an intersection into a union and renumbering keyframe tracks onto
            // the wrong shapes. Raising the stamp is what makes that build refuse the file.
            // A spec that writes neither key leaves the stamp alone, so every add/subtract-only
            // project keeps its old version AND its byte-identical JSON.
            if (usesMultiShapeMaskFeatures(src)) {
                stampedVersion = Math.max(stampedVersion, 13);
            }
            // v13 — adjustment layers (M3). NON-NEGOTIABLE, and the reason is TrackKind's:
            // an old build maps the unknown ADJUSTMENT kind to VIDEO, then autosaves that
            // coercion back, permanently changing which lane paints over which — with no error
            // and no way back. It already happened once for LAYER. Raising the stamp is what
            // makes that build refuse the file instead of quietly damaging it.
            if (src.getTimeline().usesAdjustmentLayers()) {
                stampedVersion = Math.max(stampedVersion, 13);
            }
            // v14 — a title wearing a TextLab look (TEXT-1). An older build ignores "textLook" and would autosave
            // the title without it, losing the look and its recorded light: raising the stamp makes it refuse.
            for (com.fadcam.ui.faditor.model.TextOverlayItem lookItem : src.getTimeline().getTextOverlays()) {
                if (lookItem.hasTextLook()) {
                    stampedVersion = Math.max(stampedVersion, 14);
                    break;
                }
            }
            com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.Pool transcriptPool =
                    poolingWouldPay(src)
                            ? new com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.Pool()
                            : null;
            if (transcriptPool != null) {
                stampedVersion = Math.max(stampedVersion,
                        com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.MIN_SCHEMA_VERSION);
            }
            if (src.isTrueLayerOrder()) {
                stampedVersion = Math.max(stampedVersion, FaditorProject.TRUE_LAYER_ORDER_SCHEMA_VERSION);
            }
            if (src.getTimeline().isClipsOverlapAtTransitions()) {
                stampedVersion = Math.max(stampedVersion, FaditorProject.OVERLAP_SCHEMA_VERSION);
            }
            // A Wikipedia card's record (see the constant): an older build would drop it without a word.
            for (com.fadcam.ui.faditor.model.TextOverlayItem part : src.getTimeline().getTextOverlays()) {
                if (part.getWikiSource() != null) stampedVersion = Math.max(stampedVersion, FaditorProject.WIKI_CARD_SCHEMA_VERSION);
            }
            json.addProperty("schemaVersion", stampedVersion);
            json.addProperty("id", src.getId());
            json.addProperty("name", src.getName());
            json.addProperty("createdAt", src.getCreatedAt());
            json.addProperty("lastModified", src.getLastModified());
            if (src.isMotionBlurEnabled()) json.addProperty("motionBlurEnabled", true);
            if (src.isTrueLayerOrder()) json.addProperty("layerOrder", "true");

            // Serialize timeline with clips
            JsonObject timelineJson = new JsonObject();
            JsonArray clipsArray = new JsonArray();
            for (Clip clip : src.getTimeline().getClips()) {
                clipsArray.add(serializeClipObject(projectDir, clip, transcriptPool));
            }
            timelineJson.add("clips", clipsArray);

            // Floating overlay-video (PiP) clips — M-COMP-2. Additive: the array is
            // only written when non-empty, so every pre-existing project's JSON is
            // byte-identical. Same clip serializer as the master list (one authority).
            if (!src.getTimeline().getOverlayClips().isEmpty()) {
                JsonArray overlayClipsArray = new JsonArray();
                for (Clip oc : src.getTimeline().getOverlayClips()) {
                    overlayClipsArray.add(serializeClipObject(projectDir, oc, transcriptPool));
                }
                timelineJson.add("overlayClips", overlayClipsArray);
            }

            // Adjustment layers — SPEC_ADJUSTMENT_LAYERS_FX M3. Additive in the same way, and
            // SELF-SERIALIZING (AdjustmentLayer.toJson) rather than going through a
            // serializer-side helper: the class that knows what a field means writes it.
            if (src.getTimeline().usesAdjustmentLayers()) {
                JsonArray adjustArray = new JsonArray();
                for (com.fadcam.ui.faditor.model.AdjustmentLayer al
                        : src.getTimeline().getAdjustmentLayers()) {
                    JsonObject alJson = al.toJson();
                    // STU-7 step 3: the layer's Motion Blur card, in the keys an object's card uses.
                    if (al.isRigidMotionBlurEnabled()) alJson.addProperty("rigidMotionBlur", true);
                    writeMotionBlurModes(alJson, al);
                    writeRigidMotionShutter(alJson, al.getRigidMotionShutter());
                    writeRigidMotionShutterKeys(alJson, al.getRigidMotionShutterKeys());
                    adjustArray.add(alJson);
                }
                timelineJson.add("adjustmentLayers", adjustArray);
            }

            // Paths (STU-5 primitives, hidden). Written only when there is one, so every project
            // without paths saves byte for byte as before.
            if (src.getTimeline().usesPathItems()) {
                JsonArray pathArray = new JsonArray();
                for (com.fadcam.ui.faditor.model.path.PathItem pi : src.getTimeline().getPathItems()) {
                    pathArray.add(pi.toJson());
                }
                timelineJson.add("pathItems", pathArray);
            }

            // Serialize audio clips
            JsonArray audioArray = new JsonArray();
            // A drawn wave is written once, on the first piece that has it (W1-P014): a 20 minute talk's is 60,000
            // numbers, and 318 pieces of it wrote 19 million in every save and Undo snapshot.
            java.util.Map<int[], String> waveOwner = new java.util.IdentityHashMap<>();
            for (AudioClip ac : src.getTimeline().getAudioClips()) {
                JsonObject acJson = new JsonObject();
                acJson.addProperty("id", ac.getId());
                acJson.addProperty("sourceUri", toStorageUri(projectDir, ac.getSourceUri().toString()));
                acJson.addProperty("sourceDurationMs", ac.getSourceDurationMs());
                acJson.addProperty("inPointMs", ac.getInPointMs());
                acJson.addProperty("outPointMs", ac.getOutPointMs());
                acJson.addProperty("offsetMs", ac.getOffsetMs());
                // M10 track-membership: which audio layer track this clip belongs to.
                // Omitted (→ null on load) for the default/auto-migrated "audio" track,
                // so an old-shaped or pre-M10 project's clips are indistinguishable from
                // one explicitly on the default track (Timeline#getAudioTracks()).
                if (ac.getLayerId() != null) acJson.addProperty("layerId", ac.getLayerId());
                acJson.addProperty("volumeLevel", ac.getVolumeLevel());
                // A5 stereo pan. This was MISSING: pan was a live, working control that was
                // never written to disk, so every pan the user set was silently discarded on
                // save. ProjectStorage hand-serializes every field -- nothing here is derived
                // by reflection -- so a new model field that is not added HERE simply does not
                // exist tomorrow. Found by diffing AudioClip's fields against this file's keys.
                acJson.addProperty("pan", ac.getPan());
                acJson.addProperty("muted", ac.isMuted());
                // Per-clip speed. Omit-at-default: absent => 1.0, so every project saved
                // before it stays byte-identical and loads unchanged.
                if (ac.getSpeed() != 1.0f) {
                    acJson.addProperty("speed", ac.getSpeed());
                }
                // Per-clip voice-chain opt-in. Omit-at-default: absent => false, so every
                // project saved before it stays byte-identical. (A5's lesson above applies:
                // a model field that is not added HERE simply does not exist tomorrow.)
                if (ac.isVoiceFxEnabled()) {
                    acJson.addProperty("voiceFx", true);
                }
                // Audio effect cards. Omit-when-empty: projects without them stay byte-identical.
                if (ac.getAudioFx() != null && !ac.getAudioFx().isEmpty()) {
                    acJson.add("audioFx", ac.getAudioFx().toJson());
                }
                acJson.addProperty("label", ac.getLabel());
                // Serialize waveform as int array
                int[] waveform = ac.getWaveform();
                String sameWave = waveform == null ? null : waveOwner.putIfAbsent(waveform, ac.getId());
                if (sameWave != null) {
                    acJson.addProperty("waveformOf", sameWave);   // an older build draws this piece without a wave
                } else if (waveform != null) {
                    JsonArray wfArray = new JsonArray();
                    for (int val : waveform) {
                        wfArray.add(val);
                    }
                    acJson.add("waveform", wfArray);
                }
                // Serialize volume automation keyframes (the blue envelope)
                if (ac.hasVolumeKeyframes()) {
                    JsonArray kfArr = new JsonArray();
                    for (AudioClip.VolumeKeyframe kf : ac.getVolumeKeyframes()) {
                        JsonObject kfJson = new JsonObject();
                        kfJson.addProperty("t", kf.timeMs);
                        kfJson.addProperty("v", kf.volume);
                        kfArr.add(kfJson);
                    }
                    acJson.add("volumeKeyframes", kfArr);
                    // B1.Q: absent = legacy ABSOLUTE gains (pre-multiplier projects);
                    // present = multipliers over volumeLevel, no migration on load.
                    if (ac.isEnvelopeMultiplier()) {
                        acJson.addProperty("envMul", true);
                    }
                }
                // C2.U baked-source bookkeeping — omit-at-null, tolerant on read.
                if (ac.getBakedFromUri() != null) {
                    acJson.addProperty("bakedFromUri", ac.getBakedFromUri());
                    acJson.addProperty("bakedFromFile", ac.getBakedFromFile());
                }
                // AUD-1 (E1): channel choice and pan keys; omitted when Both / flat.
                writePanShape(acJson, ac);
                // AUD-1 clean-up card: a parked (switched Off) processed file and its name; omit-at-null.
                if (ac.getParkedBakeFile() != null) acJson.addProperty("parkedBakeFile", ac.getParkedBakeFile());
                if (ac.getBakeKind() != null) acJson.addProperty("bakeKind", ac.getBakeKind());
                // Serialize transcripts + caption settings
                if (ac.hasTranscript()) {
                    JsonArray versionsArr = new JsonArray();
                    for (com.fadcam.ui.faditor.transcript.NamedTranscript nt : ac.getTranscripts()) {
                        if (transcriptPool != null) {
                            versionsArr.add(transcriptPool.intern(nt));
                        } else {
                            versionsArr.add(
                                    com.fadcam.ui.faditor.transcript.TranscriptPoolCodec
                                            .serializeVersion(nt));
                        }
                    }
                    acJson.add(transcriptPool != null
                                    ? com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.REFS_KEY
                                    : com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.INLINE_KEY,
                            versionsArr);
                    acJson.addProperty("activeTranscript", ac.getActiveTranscriptIndex());
                }
                acJson.addProperty("captionsEnabled", ac.isCaptionsEnabled());
                acJson.addProperty("captionStyleId", ac.getCaptionStyleId());
                acJson.addProperty("captionCenterX", ac.getCaptionCenterX());
                acJson.addProperty("captionCenterY", ac.getCaptionCenterY());
                // Audit 2.2: the clip serializer has written this since captions landed;
                // the audio one never did, so an audio caption's size survived into the
                // EXPORT (which reads the model) but reverted to 0.060 on the next load.
                acJson.addProperty("captionSizeFraction", ac.getCaptionSizeFraction());
                // Caption text animation on an AUDIO clip (SPEC_TEXT_ANIMATION). Same four
                // keys the clip serializer writes; absent in older projects, which read back
                // as the "NONE" default and render exactly as they did.
                acJson.addProperty("captionAnimPreset", ac.getCaptionAnimPreset());
                acJson.addProperty("captionAnimGranularity", ac.getCaptionAnimGranularity());
                acJson.addProperty("captionAnimInPct", ac.getCaptionAnimInPct());
                acJson.addProperty("captionAnimOutPct", ac.getCaptionAnimOutPct());
                if (!ac.getCaptionBindings().isEmpty()) {
                    JsonArray bindingsArr = new JsonArray();
                    for (AudioClip.CaptionBinding b : ac.getCaptionBindings()) {
                        JsonObject bj = new JsonObject();
                        bj.addProperty("transcriptId", b.transcriptId);
                        bj.addProperty("styleId", b.styleId);
                        bj.addProperty("enabled", b.enabled);
                        bj.addProperty("centerX", b.centerX);
                        bj.addProperty("centerY", b.centerY);
                        bj.addProperty("sizeFraction", b.sizeFraction);
                        bj.addProperty("label", b.label);
                        if (b.fadeInMs != 0) bj.addProperty("fadeInMs", b.fadeInMs);
                        if (b.fadeOutMs != 0) bj.addProperty("fadeOutMs", b.fadeOutMs);
                        if (b.boxWidthFraction != 0.9f) bj.addProperty("boxW", b.boxWidthFraction);
                if (b.anchor != 0) bj.addProperty("anchor", b.anchor);
                if (b.justify != 0) bj.addProperty("justify", b.justify);
                        bindingsArr.add(bj);
                    }
                    acJson.add("captionBindings", bindingsArr);
                }
                // §4.5 per-object lock (write-if-true; audio's eye = its existing mute).
                if (ac.isLocked()) acJson.addProperty("objLocked", true);
                if (ac.isFreeOfFilm()) acJson.addProperty("freeOfFilm", true);
                // D10: struck-word cuts — HAND-serialized, not gson. Omit-at-default.
                if (!ac.getRemovedSpans().isEmpty()) {
                    JsonArray spans = new JsonArray();
                    for (long[] s : ac.getRemovedSpans()) {
                        JsonArray pair = new JsonArray();
                        pair.add(s[0]);
                        pair.add(s[1]);
                        spans.add(pair);
                    }
                    acJson.add("removedSpans", spans);
                }
                audioArray.add(acJson);
            }
            timelineJson.add("audioClips", audioArray);

            // B2 cross-fades. HAND-serialized like everything else in this file — adding the
            // field to the model persists nothing (the lesson AudioClip.removedSpans cost us).
            // Omit-at-default so a project with no cross-fades stays byte-identical.
            if (!src.getTimeline().getAudioCrossfades().isEmpty()) {
                JsonArray xfArr = new JsonArray();
                for (com.fadcam.ui.faditor.model.AudioCrossfade x : src.getTimeline().getAudioCrossfades()) {
                    JsonObject xj = new JsonObject();
                    xj.addProperty("id", x.getId());
                    xj.addProperty("lowerLaneId", x.getLowerLaneId());
                    xj.addProperty("startMs", x.getStartMs());
                    xj.addProperty("endMs", x.getEndMs());
                    xj.addProperty("toLaneAbove", x.isToLaneAbove());
                    xj.addProperty("colorRgb", x.getColorRgb());
                    xfArr.add(xj);
                }
                timelineJson.add("audioCrossfades", xfArr);
            }
            // Beat marks: omitted when there are none, so a project without them is unchanged.
            if (src.getTimeline().getBeatMarks().length > 0) {
                JsonArray beats = new JsonArray();
                for (long b : src.getTimeline().getBeatMarks()) beats.add(b);
                timelineJson.add("beatMarks", beats);
                timelineJson.addProperty("beatBpm", src.getTimeline().getBeatBpm());
            }
            // W1-P020 sound groups: omitted when empty, so a project without groups is unchanged.
            if (!src.getTimeline().getAudioGroups().isEmpty()) {
                timelineJson.add("audioGroups", src.getTimeline().getAudioGroups().toJson());
            }

            // Serialize text overlays
            JsonArray overlaysArray = new JsonArray();
            for (com.fadcam.ui.faditor.model.TextOverlayItem o
                    : src.getTimeline().getTextOverlays()) {
                JsonObject oJson = new JsonObject();
                oJson.addProperty("id", o.getId());
                oJson.addProperty("text", o.getText());
                if (o.getName() != null) oJson.addProperty("name", o.getName()); // additive; absent = automatic label
                oJson.addProperty("colorInt", o.getColorInt());
                oJson.addProperty("centerX", o.getCenterX());
                oJson.addProperty("centerY", o.getCenterY());
                oJson.addProperty("sizeFraction", o.getSizeFraction());
                oJson.addProperty("rotationDeg", o.getRotationDeg());
                // Per-object FX (M7). Additive: written only when the overlay has effects.
                if (o.getFx() != null && !o.getFx().isEmpty()) {
                    oJson.add("fx", o.getFx().toJson());
                }
                if (o.getOpacity() != 1f) oJson.addProperty("opacity", o.getOpacity());
                if (!"default".equals(o.getFontFamily())) {
                    String ff = AssetResolver.toStorage(projectDir, o.getFontFamily());
                    oJson.addProperty("fontFamily", ff != null ? ff : o.getFontFamily());
                }
                // Entrance/exit animation (SPEC_TEXT_ANIMATION, text-box half). Sparse, like
                // the clip's caption zones: an overlay that was never animated writes nothing
                // and stays byte-identical to how every existing project already serialises it.
                // Rider attachment (§4A). Sparse for the same reason as the animation block: an
                // unanchored overlay — i.e. every overlay in every project written before this —
                // writes nothing and round-trips byte-identically.
                // Follows a parent in the picture (SPEC_20260924_LINKING). Sparse: absent = free.
                if (o.getSpaceLink() != null) oJson.add("spaceLink", o.getSpaceLink().toJson());
                if (o.getHostClipId() != null) {
                    oJson.addProperty("hostClipId", o.getHostClipId());
                    if (o.getHostOffsetMs() != 0L) {
                        oJson.addProperty("hostOffsetMs", o.getHostOffsetMs());
                    }
                }
                if (!"NONE".equals(o.getTextAnimPreset())) {
                    oJson.addProperty("textAnimPreset", o.getTextAnimPreset());
                }
                if (o.hasTextLook()) {
                    // TEXT-1: the look, a whole copy, its knobs, light and keys (stamps the project v14)
                    oJson.add("textLook", o.getTextLook().toJson());
                }
                if (!"BLOCK".equals(o.getTextAnimGranularity())) {
                    oJson.addProperty("textAnimGranularity", o.getTextAnimGranularity());
                }
                if (o.getTextAnimInPct() != 0f) {
                    oJson.addProperty("textAnimInPct", o.getTextAnimInPct());
                }
                if (o.getTextAnimOutPct() != 0f) {
                    oJson.addProperty("textAnimOutPct", o.getTextAnimOutPct());
                }
                if (o.getImageUri() != null) {
                    oJson.addProperty("imageUri", toStorageUri(projectDir, o.getImageUri()));
                }
                // M10 track-membership: which TEXT/STICKER layer track this item belongs
                // to. Omitted (→ null on load) for the default/auto-migrated "text" track,
                // so a pre-M10 project's overlays are indistinguishable from ones
                // explicitly on the default track (Timeline#getLayers()).
                if (o.getLayerId() != null) oJson.addProperty("layerId", o.getLayerId());
                // Time range (only when not the default whole-timeline span).
                if (o.getStartMs() != 0) oJson.addProperty("startMs", o.getStartMs());
                if (o.getEndMs() != Long.MAX_VALUE) oJson.addProperty("endMs", o.getEndMs());
                if (o.getStrokeColorInt() != android.graphics.Color.TRANSPARENT) oJson.addProperty("strokeColorInt", o.getStrokeColorInt());
                if (o.getStrokeWidthPx() > 0f) oJson.addProperty("strokeWidthPx", o.getStrokeWidthPx());
                if (o.getShadowColorInt() != 0xCC000000) oJson.addProperty("shadowColorInt", o.getShadowColorInt());
                if (o.getShadowRadiusPx() > 0f) oJson.addProperty("shadowRadiusPx", o.getShadowRadiusPx());
                if (o.getGlowColorInt() != android.graphics.Color.TRANSPARENT) oJson.addProperty("glowColorInt", o.getGlowColorInt());
                if (o.getGlowRadiusPx() > 0f) oJson.addProperty("glowRadiusPx", o.getGlowRadiusPx());
                if (o.getBackgroundColorInt() != android.graphics.Color.TRANSPARENT) oJson.addProperty("backgroundColorInt", o.getBackgroundColorInt());
                // Motion-range window — sparse like the rest: written only when set, so a project
                // that never opens the motion-range controls round-trips byte-identically.
                if (o.hasMotionRange()) {
                    oJson.addProperty("motionStartMs", o.getMotionStartMs());
                    oJson.addProperty("motionEndMs", o.getMotionEndMs());
                }
                // Keyframe tracks (animation), if any.
                if (!o.getKeyframes().isEmpty()) {
                    JsonObject tracksJson = new JsonObject();
                    for (com.fadcam.ui.faditor.keyframe.KeyframeTrack tr
                            : o.getKeyframes().tracks()) {
                        if (tr.isEmpty()) continue;
                        JsonArray kfArr = new JsonArray();
                        for (com.fadcam.ui.faditor.keyframe.Keyframe k : tr.keyframes) {
                            JsonObject kj = new JsonObject();
                            kj.addProperty("t", k.timeMs);
                            kj.addProperty("v", k.value);
                            kj.addProperty("e", k.easing.name());
                            if (k.presetOwned) kj.addProperty("p", true);
                            kfArr.add(kj);
                        }
                        tracksJson.add(tr.property, kfArr);
                    }
                    oJson.add("keyframes", tracksJson);
                }
                // Image anim preset + fade handles (SPEC_20260829_IMAGE_ANIM_PRESETS) — sparse so old projects stay byte-identical
                if (o.getImageAnimPreset() != null && o.getImageAnimPreset().kind != com.fadcam.ui.faditor.model.ImageAnimPreset.Kind.NONE) {
                    JsonObject pj = new JsonObject();
                    pj.addProperty("kind", o.getImageAnimPreset().kind.name());
                    if (o.getImageAnimPreset().zoomCenterX != 0.5f) pj.addProperty("zx", o.getImageAnimPreset().zoomCenterX);
                    if (o.getImageAnimPreset().zoomCenterY != 0.5f) pj.addProperty("zy", o.getImageAnimPreset().zoomCenterY);
                    if (o.getImageAnimPreset().zoomRegionScale != 0.68f) pj.addProperty("zs", o.getImageAnimPreset().zoomRegionScale);
                    if (o.getImageAnimPreset().rotationDelta != 0f) pj.addProperty("rot", o.getImageAnimPreset().rotationDelta);
                    oJson.add("imageAnimPreset", pj);
                }
                if (o.getImageFadeInMs() != 0) oJson.addProperty("imageFadeInMs", o.getImageFadeInMs());
                if (o.getImageFadeOutMs() != 0) oJson.addProperty("imageFadeOutMs", o.getImageFadeOutMs());
                serializeGeneratedSource(oJson, o.getGeneratedSource());
                // DOC-1j: a Markdown document names its file and keeps its look and keyed window (absent = not a document).
                if (o.getDocObject() != null) oJson.add("doc", o.getDocObject().toJson());
                // P122: the article and picture a Wikipedia card's part came from, for its credit (absent = the person's own).
                if (o.getWikiSource() != null) oJson.add("wiki", o.getWikiSource().toJson());
                // §4.5 per-object eye/lock (write-if-true — pre-§4.5 JSON unchanged).
                if (o.isHidden()) oJson.addProperty("objHidden", true);
                if (o.isProxy()) oJson.addProperty("proxy", true);
                if (o.getImageAspect() > 0f) oJson.addProperty("imageAspect", o.getImageAspect());
                // Alignment was never written, so it reset to centre on every reopen.
                if (!com.fadcam.ui.faditor.model.TextOverlayItem.ALIGN_CENTER.equals(o.getTextAlign())) {
                    oJson.addProperty("textAlign", o.getTextAlign());
                }
                if (o.getWrapEm() > 0f) oJson.addProperty("wrapEm", o.getWrapEm());
                if (o.isFitWidth()) oJson.addProperty("fitWidth", true);
                // The same gap as alignment had: bold, italic, underline, letter case and the shadow's angle and
                // distance were never written, so they reset on every reopen (and after a cross-session undo,
                // which restores from this JSON). Written only when not the default: old files stay byte-identical.
                if (o.isBold()) oJson.addProperty("bold", true);
                if (o.isItalic()) oJson.addProperty("italic", true);
                if (o.isUnderline()) oJson.addProperty("underline", true);
                if (!com.fadcam.ui.faditor.model.TextOverlayItem.CASE_NONE.equals(o.getTextCase())) {
                    oJson.addProperty("textCase", o.getTextCase());
                }
                if (o.getShadowAngleDeg() != 0f) oJson.addProperty("shadowAngleDeg", o.getShadowAngleDeg());
                if (o.getShadowDistancePx() != 4f) oJson.addProperty("shadowDistancePx", o.getShadowDistancePx());
                if (o.isLocked()) oJson.addProperty("objLocked", true);
                // Image-overlay drawer state (M-IMG-1). All sparse defaults:
                // passThrough/scaleLinked false/true and blend "NORMAL" write nothing,
                // so every pre-existing project stays byte-identical.
                if (o.isPassThrough()) oJson.addProperty("passThrough", true);
                if (o.isRigidMotionBlurEnabled()) oJson.addProperty("rigidMotionBlur", true);
                writeMotionBlurModes(oJson, o);
                writeRigidMotionShutter(oJson, o.getRigidMotionShutter());
                writeRigidMotionShutterKeys(oJson, o.getRigidMotionShutterKeys());
                if (!o.isScaleLinked()) oJson.addProperty("scaleLinked", false);
                // SPEC B rotation pivot — sparse like the rest: a centre pivot (every overlay
                // in every project written before this) writes nothing and stays
                // byte-identical. The setter snaps to the nine anchors, so a saved value
                // round-trips exactly.
                if (!o.isRotationPivotCentre()) {
                    oJson.addProperty("pivotX", o.rotationPivotXNorm());
                    oJson.addProperty("pivotY", o.rotationPivotYNorm());
                }
                if (o.getScaleX() != 1f) oJson.addProperty("scaleX", o.getScaleX());
                if (o.getScaleY() != 1f) oJson.addProperty("scaleY", o.getScaleY());
                // SPEC G mirror — sparse like the sprite family's flipH/flipV: an unmirrored
                // overlay (every overlay in every project written before this) writes nothing
                // and round-trips byte-identically. Absent on read = false (the field default).
                if (o.isFlipH()) oJson.addProperty("flipH", true);
                if (o.isFlipV()) oJson.addProperty("flipV", true);
                // Corner pin / skew. Eight sparse keys, written ONLY when a corner has been
                // dragged off zero — an undistorted overlay (i.e. every overlay in every project
                // written before corner pin existed) adds nothing to the file and round-trips
                // byte-identically. The eight KEYFRAME tracks need no code here at all: the
                // generic track loop below writes any track name the model created.
                for (int pc = 0; pc < 4; pc++) {
                    for (int pa = 0; pa < 2; pa++) {
                        float pv = o.getCornerPin(pc, pa);
                        if (pv != 0f) {
                            oJson.addProperty(
                                    com.fadcam.ui.faditor.model.CornerPin.jsonKeyFor(pc, pa), pv);
                        }
                    }
                }
                if (!"NORMAL".equals(o.getOverlayBlendMode())) {
                    oJson.addProperty("overlayBlendMode", o.getOverlayBlendMode());
                }
                com.fadcam.ui.faditor.model.CompositingSpec oComp = o.getCompositing();
                if (oComp != null && !oComp.isEmpty()) {
                    oJson.add("compositing", oComp.toJson());
                }
                // SPEC E mesh ("mesh"): omitted when absent/identity so untouched use saves
                // byte-identically (MeshWarpSpec.toJson returns null then — same omit-empty
                // discipline as KeyframeCodec). TEXT TOO since 2026-09-24: text bends (b6342482,
                // both renderers draw it), and the old "v1 images only" gate here dropped a text
                // bend on every save — JoyRaptor: "text does not bend". An unbent box still writes
                // nothing, so every existing project saves byte-identically.
                com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec oMesh = o.getMesh();
                if (oMesh != null) {
                    try {
                        com.google.gson.JsonObject mj = oMesh.toJson();
                        if (mj != null) oJson.add("mesh", mj);
                    } catch (Exception ignored) {
                        // A bend that cannot serialize costs the bend, never the overlay.
                    }
                }
                if (o.isImage()) {
                    // SPEC_20260915_PUPPET_UI rig ("puppet"): pin names and types, bones and the
                    // character settings — everything the deformer does NOT need. Same omit-empty
                    // discipline: PuppetRigJson.toJson returns null for a rig with no pins, so an
                    // image that was never rigged saves byte-identically and no schema bump is
                    // needed to open an old project.
                    try {
                        com.google.gson.JsonObject pj =
                                com.fadcam.ui.faditor.puppet.PuppetRigJson.toJson(o.getPuppet());
                        if (pj != null) oJson.add("puppet", pj);
                    } catch (Exception ignored) {
                        // A rig that cannot serialize costs the rig, never the overlay.
                    }
                }
                serializeTimerSpec(oJson, o.getTimerSpec());
                // W5-2 rich text spans (§3.8). Sparse: an overlay with no per-selection
                // formatting writes nothing, so every pre-W5-2 project round-trips
                // byte-identically.
                if (o.hasStyleSpans()) {
                    JsonArray spansArr = new JsonArray();
                    for (StyleSpan s : o.getStyleSpans()) {
                        JsonObject sj = new JsonObject();
                        StyleSpan.toJson(s, sj);
                        // Relativize fontFamily inside span if it points inside project
                        if (sj.has("f") && !sj.get("f").isJsonNull()) {
                            String ff = sj.get("f").getAsString();
                            String rel = AssetResolver.toStorage(projectDir, ff);
                            if (rel != null && !rel.equals(ff)) sj.addProperty("f", rel);
                        }
                        spansArr.add(sj);
                    }
                    oJson.add("styleSpans", spansArr);
                }
                overlaysArray.add(oJson);
            }
            timelineJson.add("textOverlays", overlaysArray);

            // Serialize waveform visualizer overlays (schema v7)
            if (!src.getTimeline().getWaveformOverlays().isEmpty()) {
                JsonArray wfArray = new JsonArray();
                for (com.fadcam.ui.faditor.model.WaveformOverlayInstance wo
                        : src.getTimeline().getWaveformOverlays()) {
                    JsonObject wj = new JsonObject();
                    wj.addProperty("id", wo.getId());
                    wj.addProperty("styleId", wo.getStyleId());
                    if (wo.getName() != null) wj.addProperty("name", wo.getName()); // additive
                    if (wo.getAudioSourceRef() != null) {
                        wj.addProperty("audioSourceRef", wo.getAudioSourceRef());
                    }
                    if (wo.getStartMs() != 0) wj.addProperty("startMs", wo.getStartMs());
                    if (wo.getSpaceLink() != null) wj.add("spaceLink", wo.getSpaceLink().toJson());
                    if (wo.getEndMs() != Long.MAX_VALUE) wj.addProperty("endMs", wo.getEndMs());
                    wj.addProperty("centerX", wo.getCenterX());
                    wj.addProperty("centerY", wo.getCenterY());
                    wj.addProperty("widthFraction", wo.getWidthFraction());
                    wj.addProperty("heightFraction", wo.getHeightFraction());
                    if (wo.getRotationDeg() != 0f) wj.addProperty("rotationDeg", wo.getRotationDeg());
                    // Keys on position / width / height / rotation: the same { property: [ {t,v,e} ] }
                    // shape overlays and sprites use, written only when there are any.
                    if (!wo.getKeyframes().isEmpty()) {
                        JsonObject wkeys = new JsonObject();
                        for (com.fadcam.ui.faditor.keyframe.KeyframeTrack tr : wo.getKeyframes().tracks()) {
                            if (tr.isEmpty()) continue;
                            JsonArray arr = new JsonArray();
                            for (com.fadcam.ui.faditor.keyframe.Keyframe k : tr.keyframes) {
                                JsonObject kj = new JsonObject();
                                kj.addProperty("t", k.timeMs);
                                kj.addProperty("v", k.value);
                                kj.addProperty("e", k.easing.name());
                                arr.add(kj);
                            }
                            wkeys.add(tr.property, arr);
                        }
                        wj.add("keyframes", wkeys);
                    }
                    if (wo.getJustify() >= 0) wj.addProperty("justify", wo.getJustify());
                    if (wo.getDataMode() >= 0) wj.addProperty("dataMode", wo.getDataMode());
                    if (wo.isHorizontalMirror()) wj.addProperty("hMirror", true);
                    if (wo.getCenterMode() >= 0) wj.addProperty("centerMode", wo.getCenterMode());
                    if (wo.getRenderMode() != 0) wj.addProperty("renderMode", wo.getRenderMode());
                    if (Math.abs(wo.getRadialRingSize() - 0.35f) > 0.01f) wj.addProperty("radialRingSize", wo.getRadialRingSize());
                    if (wo.getFrequencyRangeLowHz() != 20) wj.addProperty("freqLowHz", wo.getFrequencyRangeLowHz());
                    if (wo.getFrequencyRangeHighHz() != 20000) wj.addProperty("freqHighHz", wo.getFrequencyRangeHighHz());
                    if (wo.getBandCountOverride() != 0) wj.addProperty("bandCount", wo.getBandCountOverride());
                    if (wo.getBarWidthOverrideDp() > 0f) wj.addProperty("barWidthDp", wo.getBarWidthOverrideDp());
                    if (wo.getBarGapOverrideDp() > 0f) wj.addProperty("barGapDp", wo.getBarGapOverrideDp());
                    if (wo.getColorOverride() != null) wj.addProperty("colorOverride", wo.getColorOverride());
                    if (wo.getSensitivityOverride() > 0f) wj.addProperty("sensitivity", wo.getSensitivityOverride());
                    // FADE_KNOBS §2.5 (tolerant, absent = 0)
                    if (wo.getFadeInMs() != 0) wj.addProperty("fadeInMs", wo.getFadeInMs());
                    if (wo.getFadeOutMs() != 0) wj.addProperty("fadeOutMs", wo.getFadeOutMs());
                    if (wo.getGradientStartOverride() != null && wo.getGradientEndOverride() != null) {
                        wj.addProperty("gradStart", wo.getGradientStartOverride());
                        wj.addProperty("gradEnd", wo.getGradientEndOverride());
                    }
                    // SPEC_VIZ_ENGINE §4 (Layers UI lane): inline custom layer stack (absent = null,
                    // so every pre-Layers-UI project round-trips byte-identical).
                    if (wo.getCustomStyleJson() != null) {
                        wj.addProperty("customStyleJson", wo.getCustomStyleJson());
                    }
                    // VisLab look drawn instead of the style (absent = classic style).
                    if (wo.getVisLook() != null) wj.addProperty("visLook", wo.getVisLook());
                    if (wo.getVisBrand() != null) wj.addProperty("visBrand", wo.getVisBrand());   // absent = the look's own colours
                    // How it mixes with what is beneath it (absent = NORMAL; the same key a picture
                    // and a PiP use, so every older project round-trips byte-identical).
                    if (!"NORMAL".equals(wo.getOverlayBlendMode())) {
                        wj.addProperty("overlayBlendMode", wo.getOverlayBlendMode());
                    }
                    // Its keyframable VisLab values (look keys, Reactivity, Fade); absent = defaults.
                    if (!wo.getVisKeys().isDefault()) wj.add("vis", wo.getVisKeys().toJson());
                    // Look layers following other objects (R8); absent = none.
                    if (!wo.getVisFollow().isEmpty()) {
                        JsonObject vf = new JsonObject();
                        for (java.util.Map.Entry<String, String> e : wo.getVisFollow().entrySet()) {
                            vf.addProperty(e.getKey(), e.getValue());
                        }
                        wj.add("visFollow", vf);
                    }
                    // Follows that keep their place: the object's pose when chosen (R8).
                    if (!wo.getVisFollowBase().isEmpty()) {
                        JsonObject vb = new JsonObject();
                        for (java.util.Map.Entry<String, String> e : wo.getVisFollowBase().entrySet()) {
                            vb.addProperty(e.getKey(), e.getValue());
                        }
                        wj.add("visFollowBase", vb);
                    }
                    // What each follow copies, when not all of it (R8).
                    if (!wo.getVisFollowParts().isEmpty()) {
                        JsonObject vp = new JsonObject();
                        for (java.util.Map.Entry<String, String> e : wo.getVisFollowParts().entrySet()) {
                            vp.addProperty(e.getKey(), e.getValue());
                        }
                        wj.add("visFollowParts", vp);
                    }
                    // Look picture layers showing a Studio picture or title (R9); absent = none.
                    if (!wo.getVisShow().isEmpty()) {
                        JsonObject vs = new JsonObject();
                        for (java.util.Map.Entry<String, String> e : wo.getVisShow().entrySet()) {
                            vs.addProperty(e.getKey(), e.getValue());
                        }
                        wj.add("visShow", vs);
                    }
                    // G5 attach/detach (tolerant, absent = detached — every pre-G5 project)
                    if (wo.getAttachedClipId() != null) {
                        wj.addProperty("attachedClipId", wo.getAttachedClipId());
                        wj.addProperty("attachOffsetMs", wo.getAttachOffsetMs());
                        if (wo.getAttachDurationMs() != Long.MAX_VALUE) {
                            wj.addProperty("attachDurationMs", wo.getAttachDurationMs());
                        }
                        if (wo.isStratified()) wj.addProperty("stratified", true);
                    }
                    // §4.5 per-object eye/lock (write-if-true). For EVERY visualizer: these sat
                    // inside the attach block above, so a free visualizer lost its hidden and
                    // locked state on save while the reader (which reads them for all) waited.
                    if (wo.isHidden()) wj.addProperty("objHidden", true);
                    if (wo.isLocked()) wj.addProperty("objLocked", true);
                    wfArray.add(wj);
                }
                timelineJson.add("waveformOverlays", wfArray);
            }

            // G9 link groups (tolerant: absent = unlinked, every pre-G9 project). PERSISTED
            // ad-hoc groups only — the transient G5-preset groups live in a separate Timeline
            // list this writer never touches (PLAN_G9_LINK_ENGINE.md §4.1).
            if (!src.getTimeline().getLinkGroups().isEmpty()) {
                JsonArray lgArray = new JsonArray();
                for (com.fadcam.ui.faditor.layers.LinkGroup g : src.getTimeline().getLinkGroups()) {
                    JsonObject gj = new JsonObject();
                    gj.addProperty("id", g.id);
                    JsonArray props = new JsonArray();
                    for (com.fadcam.ui.faditor.layers.LinkedProperty p : g.properties) {
                        props.add(p.name());
                    }
                    gj.add("properties", props);
                    JsonArray members = new JsonArray();
                    for (com.fadcam.ui.faditor.layers.LinkMember m : g.members) {
                        // Deleted things stay in their group until the project closes, for Undo; they are not saved.
                        if (src.getTimeline().resolveLinkStartMs(m.kind, m.id) == Long.MIN_VALUE) continue;
                        JsonObject mj = new JsonObject();
                        mj.addProperty("kind", m.kind);
                        mj.addProperty("id", m.id);
                        if (m.isHost) mj.addProperty("host", true);
                        if (m.hostOffsetMs != com.fadcam.ui.faditor.layers.LinkMember.UNSET) {
                            mj.addProperty("hostOffsetMs", m.hostOffsetMs);
                        }
                        members.add(mj);
                    }
                    if (members.size() < 2) continue;
                    gj.add("members", members);
                    lgArray.add(gj);
                }
                timelineJson.add("linkGroups", lgArray);
            }

            // Serialize placed sprite overlays (schema v9, PLAN_SPRITE_ANIMATION S1).
            // Sparse-write like every other overlay family; frame track entries are
            // {t, c} (direct cell) or {t, p} (preset ref); keyframes reuse the exact
            // text-overlay tracks shape.
            if (!src.getTimeline().getSpriteOverlays().isEmpty()) {
                JsonArray spArray = new JsonArray();
                for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem so
                        : src.getTimeline().getSpriteOverlays()) {
                    JsonObject sj = new JsonObject();
                    sj.addProperty("id", so.getId());
                    sj.addProperty("sheetId", so.getSheetId());
                    if (so.getName() != null) sj.addProperty("name", so.getName()); // additive
                    sj.addProperty("centerX", so.getCenterX());
                    sj.addProperty("centerY", so.getCenterY());
                    sj.addProperty("sizeFraction", so.getSizeFraction());
                    if (so.getRotationDeg() != 0f) sj.addProperty("rotationDeg", so.getRotationDeg());
                    if (so.getOpacity() != 1f) sj.addProperty("opacity", so.getOpacity());
                    // FADE_KNOBS §2.5 (tolerant, absent = 0)
                    if (so.getFadeInMs() != 0) sj.addProperty("fadeInMs", so.getFadeInMs());
                    if (so.getFadeOutMs() != 0) sj.addProperty("fadeOutMs", so.getFadeOutMs());
                    if (so.isFlipH()) sj.addProperty("flipH", true);
                    if (so.getCellAspect() > 0f) sj.addProperty("cellAspect", so.getCellAspect());
                    if (so.isFlipV()) sj.addProperty("flipV", true);
                    if (so.getStartMs() != 0) sj.addProperty("startMs", so.getStartMs());
                    // Follows a parent in the picture (SPEC_20260924_LINKING). Absent = free.
                    if (so.getSpaceLink() != null) sj.add("spaceLink", so.getSpaceLink().toJson());
                    if (so.getEndMs() != Long.MAX_VALUE) sj.addProperty("endMs", so.getEndMs());
                    if (so.getLayerId() != null) sj.addProperty("layerId", so.getLayerId());
                    if (!"hold".equals(so.getEndBehavior())) sj.addProperty("endBehavior", so.getEndBehavior());
                    // SPEC_IMAGE_SEQUENCE §6: the INTENT to continue. endMs is always a
                    // resolved concrete number, so only the intent needs persisting —
                    // and only when set, keeping every existing project byte-identical.
                    if (so.isContinuesUntilBlocked()) sj.addProperty("continues", true);
                    // §2a ABSOLUTE left-trim: which frame the run starts on. Omitted at 0,
                    // which is every sequence that has never been left-trimmed.
                    if (so.getSequenceStartFrame() > 0) {
                        sj.addProperty("startFrame", so.getSequenceStartFrame());
                    }
                    // Avatar performance (bake-to-keyframes): additive, sparse.
                    // The track self-serializes (schemaVersion + tolerant read).
                    if (so.getAvatarRigId() != null) {
                        sj.addProperty("avatarRigId", so.getAvatarRigId());
                    }
                    if (so.getAvatarTrack() != null && !so.getAvatarTrack().isEmpty()) {
                        sj.add("avatarTrack", so.getAvatarTrack().toJson());
                    }
                    // A new-format character (Avatar build, slice 2): additive, sparse.
                    if (so.getCharacterRef() != null) sj.addProperty("characterRef", so.getCharacterRef());
                    if (so.getCharacterUid() != null) sj.addProperty("characterUid", so.getCharacterUid());
                    if (so.getCharacterTake() != null) sj.addProperty("characterTake", so.getCharacterTake());
                    if (so.getCharacterActing() != null) sj.addProperty("characterActing", so.getCharacterActing());
                    if (so.getCharacterTakeOffsetMs() > 0) sj.addProperty("characterTakeOffsetMs", so.getCharacterTakeOffsetMs());
                    if (!so.getFrameTrack().isEmpty()) {
                        JsonArray ftArr = new JsonArray();
                        for (com.fadcam.ui.faditor.sprite.FrameTrack.Key k
                                : so.getFrameTrack().keys()) {
                            JsonObject kj = new JsonObject();
                            kj.addProperty("t", k.timeMs);
                            if (k.presetId != null) kj.addProperty("p", k.presetId);
                            else kj.addProperty("c", k.cellIndex);
                            // A split's right half, part-way into its run (STUDIO-01).
                            if (k.presetId != null && k.phaseMs > 0) {
                                kj.addProperty("ph", k.phaseMs);
                            }
                            ftArr.add(kj);
                        }
                        sj.add("frameTrack", ftArr);
                    }
                    if (!so.getKeyframes().isEmpty()) {
                        JsonObject tracksJson = new JsonObject();
                        for (com.fadcam.ui.faditor.keyframe.KeyframeTrack tr
                                : so.getKeyframes().tracks()) {
                            if (tr.isEmpty()) continue;
                            JsonArray kfArr = new JsonArray();
                            for (com.fadcam.ui.faditor.keyframe.Keyframe k : tr.keyframes) {
                                JsonObject kj = new JsonObject();
                                kj.addProperty("t", k.timeMs);
                                kj.addProperty("v", k.value);
                                kj.addProperty("e", k.easing.name());
                                if (k.presetOwned) kj.addProperty("p", true);
                                kfArr.add(kj);
                            }
                            tracksJson.add(tr.property, kfArr);
                        }
                        sj.add("keyframes", tracksJson);
                    }
                    // SPEC Z slice 1 — the sprite's own distortion. Written with EXACTLY the
                    // image overlay's contract (see the corner-pin block above): eight sparse
                    // keys, each present only when that corner has been dragged off zero, and a
                    // "mesh" object only when a bend is actually authored. So a project with no
                    // warped sprite adds not one byte and round-trips identically, and a reader
                    // that predates this drops both members without noticing — the same tolerance
                    // MeshWarpSpec already relies on. The eight KEYFRAME tracks need no code:
                    // the generic track loop above writes any track name the model created.
                    for (int pc = 0; pc < 4; pc++) {
                        for (int pa = 0; pa < 2; pa++) {
                            float pv = so.getCornerPin(pc, pa);
                            if (pv != 0f) {
                                sj.addProperty(com.fadcam.ui.faditor.model.CornerPin
                                        .jsonKeyFor(pc, pa), pv);
                            }
                        }
                    }
                    com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec soMesh = so.getMesh();
                    if (soMesh != null) {
                        try {
                            JsonObject smj = soMesh.toJson();
                            if (smj != null) sj.add("mesh", smj);
                        } catch (Exception ignored) {
                            // A bend that cannot serialize costs the bend, never the sprite.
                        }
                    }
                    // The sprite's own effects (owner 11-28). Additive: written only when it has some.
                    if (so.getFx() != null && !so.getFx().isEmpty()) sj.add("fx", so.getFx().toJson());
                    // §4.5 per-object eye/lock (write-if-true).
                    if (so.isHidden()) sj.addProperty("objHidden", true);
                    if (so.isLocked()) sj.addProperty("objLocked", true);
                    if (so.isRigidMotionBlurEnabled()) sj.addProperty("rigidMotionBlur", true);
                    writeMotionBlurModes(sj, so);
                    writeRigidMotionShutter(sj, so.getRigidMotionShutter());
                    writeRigidMotionShutterKeys(sj, so.getRigidMotionShutterKeys());
                    spArray.add(sj);
                }
                timelineJson.add("spriteOverlays", spArray);
            }

            // Serialize transitions
            if (!src.getTimeline().getTransitions().isEmpty()) {
                JsonArray transArray = new JsonArray();
                for (com.fadcam.ui.faditor.model.Transition t
                        : src.getTimeline().getTransitions()) {
                    JsonObject tj = new JsonObject();
                    tj.addProperty("type", t.type.name());
                    tj.addProperty("durationMs", t.durationMs);
                    tj.addProperty("clipIndex", t.clipIndex);
                    if (t.fuzziness > 0) tj.addProperty("fuzziness", t.fuzziness);
                    // STU-1m: no key means squeeze (every project saved before the choice existed)
                    if (!t.squeeze) tj.addProperty("squeeze", false);
                    if (t.type == com.fadcam.ui.faditor.model.Transition.Type.GL_SHADER) {
                        if (t.glTransitionId != null) tj.addProperty("glTransitionId", t.glTransitionId);
                        if (t.paramOverrides != null && !t.paramOverrides.isEmpty()) {
                            JsonObject params = new JsonObject();
                            for (java.util.Map.Entry<String, Float> e : t.paramOverrides.entrySet()) {
                                params.addProperty(e.getKey(), e.getValue());
                            }
                            tj.add("paramOverrides", params);
                        }
                    }
                    transArray.add(tj);
                }
                timelineJson.add("transitions", transArray);
            }

            // ── Schema-v8 additive layer block (PLAN Part 2 + §4.1) ──────
            // Written alongside the v7 flat lists (dual-write). Payloads are NOT
            // duplicated here — each layer item references its payload in the flat
            // lists by discriminator + id (§4.2). Old builds ignore this key.
            timelineJson.addProperty("rippleMode", src.getTimeline().getRippleMode());
            // W1-P014 (G1): when somebody talks, for music that steps back; only a project that has such music.
            if (!src.getTimeline().getTalkOf().isEmpty()) {
                JsonArray talk = new JsonArray();
                for (long[] r : src.getTimeline().getTalk()) { talk.add(r[0]); talk.add(r[1]); }
                timelineJson.add("talk", talk);
                timelineJson.addProperty("talkOf", src.getTimeline().getTalkOf());
            }
            // STU-5 choice A: written when on, and as false once the new clock is the default (so a project switched
            // back to the older clock stays there; absent means a project older than the choice, which moves on load).
            // Until then an off project keeps byte-identical JSON.
            if (src.getTimeline().isClipsOverlapAtTransitions()) {
                timelineJson.addProperty("clipsOverlapAtTransitions", true);
            } else if (com.fadcam.ui.faditor.model.OverlapMigration.ENABLED) {
                timelineJson.addProperty("clipsOverlapAtTransitions", false);
            }
            // STU-5g: written only when captions end at the cut; absent = they fade across the overlap (the default)
            if (src.getTimeline().isCaptionsEndAtCut()) timelineJson.addProperty("captionsEndAtCut", true);
            JsonObject layersBlock = new JsonObject();
            layersBlock.add("masterTrack", serializeTrack(src.getTimeline().getMasterTrack()));
            JsonArray layersArr = new JsonArray();
            for (com.fadcam.ui.faditor.layers.Track t : src.getTimeline().getLayers()) {
                layersArr.add(serializeTrack(t));
            }
            layersBlock.add("layers", layersArr);
            JsonArray audioTracksArr = new JsonArray();
            for (com.fadcam.ui.faditor.layers.Track t : src.getTimeline().getAudioTracks()) {
                audioTracksArr.add(serializeTrack(t));
            }
            layersBlock.add("audioTracks", audioTracksArr);
            // 12-13 (additive): a visualizer row's flags, chiefly its z order (Move up/down puts a
            // visualizer in front of or behind other lanes). Flags only: its payload is the flat
            // waveformOverlays list. Absent unless some visualizer row carries a flag.
            JsonArray vizTracksArr = new JsonArray();
            for (com.fadcam.ui.faditor.layers.Track t : src.getTimeline().getVisualizerTracks()) {
                if (t.getZIndex() == 0 && !t.isCollapsed() && !t.isHidden() && !t.isLocked() && !t.isMuted()) continue;
                JsonObject vj = new JsonObject();
                vj.addProperty("id", t.getId());
                vj.addProperty("zIndex", t.getZIndex());
                vj.addProperty("collapsed", t.isCollapsed());
                vj.addProperty("hidden", t.isHidden());
                vj.addProperty("locked", t.isLocked());
                vj.addProperty("muted", t.isMuted());
                vizTracksArr.add(vj);
            }
            if (vizTracksArr.size() > 0) layersBlock.add("visualizerTracks", vizTracksArr);
            // M10: the persistent list of user-created track DEFINITIONS (id/kind/name),
            // independent of whether they currently hold any items — this is what lets a
            // freshly-created EMPTY layer track survive a save/reload (Timeline#createLayerTrack).
            // Redundant with (but more explicit/robust than) re-deriving membership from the
            // "layers"/"audioTracks" arrays above, which only round-trip a track that
            // {@code getLayers()}/{@code getAudioTracks()} actually produced.
            JsonArray trackDefsArr = new JsonArray();
            for (com.fadcam.ui.faditor.layers.LayerTrackDef def : src.getTimeline().getExtraLayerTracks()) {
                JsonObject dj = new JsonObject();
                dj.addProperty("id", def.getId());
                dj.addProperty("kind", def.getKind().name());
                dj.addProperty("name", def.getName());
                trackDefsArr.add(dj);
            }
            layersBlock.add("trackDefs", trackDefsArr);
            // PHASE-P P1 (additive): user renames of the DEFAULT "text"/"audio"/"sprite"
            // tracks live in the TrackFlags side-table (customName) — those tracks have
            // no LayerTrackDef to carry a name. Serialized as {trackId: name}; absent
            // for every project that never renamed a default track.
            JsonObject trackNamesObj = new JsonObject();
            for (java.util.Map.Entry<String, com.fadcam.ui.faditor.layers.TrackFlags> e
                    : src.getTimeline().getAllTrackFlags().entrySet()) {
                if (e.getValue().customName != null && !e.getValue().customName.isEmpty()) {
                    trackNamesObj.addProperty(e.getKey(), e.getValue().customName);
                }
            }
            if (trackNamesObj.size() > 0) {
                layersBlock.add("trackNames", trackNamesObj);
            }
            timelineJson.add("layers", layersBlock);

            json.add("timeline", timelineJson);

            // The transcript pool the clip/audio serializers above interned into. Attached
            // after the timeline because that is when it is complete; the reader looks it up
            // by key, so position is irrelevant.
            if (transcriptPool != null && !transcriptPool.isEmpty()) {
                json.add(com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.POOL_KEY,
                        transcriptPool.toJson());
                if (transcriptPool.forkCount() > 0) {
                    // Two instances shared one id — an unmerged fork (TranscriptSharing). Not
                    // an error here (each got its own entry, so nothing is lost), but worth a
                    // line: it means the sharing migration has not run on this project yet.
                    FLog.d(TAG, "transcriptPool: " + transcriptPool.size() + " entries, "
                            + transcriptPool.forkCount() + " of them unmerged forks");
                }
            }

            // Serialize sprite-sheet definitions (schema v9, project level). The sheet's
            // own toJson emits the in-memory URI; convert to project://-relative here so
            // the sheet image travels with the project bundle (imageUri convention).
            if (!src.getSpriteSheets().isEmpty()) {
                JsonArray sheetsArr = new JsonArray();
                for (com.fadcam.ui.faditor.sprite.SpriteSheet sheet : src.getSpriteSheets()) {
                    JsonObject shJson = sheet.toJson();
                    shJson.addProperty("sheetUri", toStorageUri(projectDir, sheet.getSheetUri()));
                    // An image SEQUENCE's cells are N separate files, and every one of them is
                    // project media in exactly the way sheetUri is. Relativising only sheetUri
                    // would make "make project self-contained" copy one frame of a 240-frame
                    // sequence and leave the rest pointing outside the bundle.
                    if (sheet.isSequence()) {
                        JsonArray fu = new JsonArray();
                        for (String u : sheet.getFrameUris()) fu.add(toStorageUri(projectDir, u));
                        shJson.add("frameUris", fu);
                    }
                    sheetsArr.add(shJson);
                }
                json.add("spriteSheets", sheetsArr);
            }

            // Serialize avatar rigs (schema v10, project level; self-serializing model).
            if (!src.getAvatarRigs().isEmpty()) {
                JsonArray rigsArr = new JsonArray();
                for (com.fadcam.ui.faditor.avatar.AvatarRig rig : src.getAvatarRigs()) {
                    rigsArr.add(rig.toJson());
                }
                json.add("avatarRigs", rigsArr);
            }

            // Serialize canvas preset
            json.addProperty("canvasPreset", src.getCanvasPreset());

            // Serialize pinned asset directory (schema v3+)
            if (src.getPinnedAssetDir() != null) {
                json.addProperty("pinnedAssetDir", src.getPinnedAssetDir());
            }
            if (!src.getAssetDirHistory().isEmpty()) {
                JsonArray histArr = new JsonArray();
                for (String s : src.getAssetDirHistory()) histArr.add(s);
                json.add("assetDirHistory", histArr);
            }

            // Serialize export settings
            JsonObject exportJson = new JsonObject();
            if (src.getExportSettings().isSurround51()) exportJson.addProperty("surround51", true);   // W1-P019
            exportJson.addProperty("resolution", src.getExportSettings().getResolution().name());
            exportJson.addProperty("quality", src.getExportSettings().getQuality().name());
            exportJson.addProperty("format", src.getExportSettings().getFormat().name());
            exportJson.addProperty("cleanAudio", src.getExportSettings().isCleanAudio());
            json.add("exportSettings", exportJson);

            return json;
        }
    }

    /**
     * Custom deserializer for FaditorProject (rebuilds from flat JSON).
     */
    private class ProjectDeserializer implements JsonDeserializer<FaditorProject> {
        @Override
        public FaditorProject deserialize(JsonElement json, Type typeOfT,
                                          JsonDeserializationContext context)
                throws JsonParseException {
            JsonObject obj = json.getAsJsonObject();
            // Expand a v12 transcript pool back into the inline per-clip shape BEFORE anything
            // below reads the tree, so the clip/audio deserializers keep seeing exactly the one
            // input shape they have always seen. A non-pooled file is untouched by this.
            final com.fadcam.ui.faditor.transcript.OneWordList soundWords = new com.fadcam.ui.faditor.transcript.OneWordList();
            int danglingRefs = com.fadcam.ui.faditor.transcript.TranscriptPoolCodec.expand(obj);
            if (danglingRefs > 0) {
                FLog.w(TAG, "transcriptPool: " + danglingRefs
                        + " ref(s) named a missing pool entry; those versions were dropped");
            }
            // Resolve project://<relative> asset paths against this project's dir.
            String projectIdForPaths = obj.has("id") ? obj.get("id").getAsString() : null;
            File projectDir = projectIdForPaths != null
                    ? getProjectDir(projectIdForPaths) : projectsRoot;

            // Restore schema version (defaults to 0 for very old projects)
            int schemaVersion = hasValue(obj, "schemaVersion")
                    ? obj.get("schemaVersion").getAsInt() : 0;

            String name = hasValue(obj, "name") ? obj.get("name").getAsString() : "Untitled";

            // Restore project with original ID and timestamps
            FaditorProject project;
            if (obj.has("id") && obj.has("createdAt")) {
                String id = obj.get("id").getAsString();
                long createdAt = obj.get("createdAt").getAsLong();
                long lastModified = hasValue(obj, "lastModified")
                        ? obj.get("lastModified").getAsLong() : createdAt;
                project = new FaditorProject(id, name, createdAt, lastModified);
            } else {
                project = new FaditorProject(name);
            }
            // The save time as the file has it. Restoring fields below goes through setters that stamp "edited now"
            // (setCanvasPreset, setPinnedAssetDir), so without this every read said the project had just changed:
            // Joybot's before/after compare then showed "Changed" with an Undo after a read-only request (BOT1-e).
            final long savedStamp = project.getLastModified();
            // Downgrade guard (PLAN §4.1(2)). Previously this UNCONDITIONALLY stamped
            // the running SCHEMA_VERSION onto every loaded project — so a project written
            // by a NEWER build, opened here, would be silently re-saved at our (older)
            // version, dropping the unknown newer data. Instead: keep the on-disk version,
            // and if it is newer than we understand, mark the project read-only so the
            // save path refuses to overwrite it.
            JsonElement motionBlurEnabled = obj.get("motionBlurEnabled");
            if (motionBlurEnabled != null && motionBlurEnabled.isJsonPrimitive()
                    && motionBlurEnabled.getAsJsonPrimitive().isBoolean()) {
                project.setMotionBlurEnabled(motionBlurEnabled.getAsBoolean());
            }
            JsonElement layerOrder = obj.get("layerOrder");
            if (layerOrder != null && layerOrder.isJsonPrimitive()
                    && layerOrder.getAsJsonPrimitive().isString()) {
                project.setTrueLayerOrder("true".equals(layerOrder.getAsString()));
            }
            int runningVersion = com.fadcam.ui.faditor.model.FaditorProject.SCHEMA_VERSION;
            if (schemaVersion > runningVersion) {
                project.setSchemaVersion(schemaVersion);          // preserve the newer stamp
                project.setLoadedFromNewerVersion(true);
                FLog.w(TAG, "Project '" + name + "' was written by a NEWER build (schema v"
                        + schemaVersion + " > running v" + runningVersion
                        + "); opening read-only to avoid a lossy downgrade.");
            } else {
                // Same-or-older on-disk version: adopt the running version. The dual-write
                // serializer re-decides v7-vs-v8 on the next save via usesLayerFeatures().
                project.setSchemaVersion(runningVersion);
            }

            // Restore timeline clips
            if (hasValue(obj, "timeline")) {
                JsonObject timelineJson = obj.getAsJsonObject("timeline");
                if (hasValue(timelineJson, "clips")) {
                    JsonArray clips = timelineJson.getAsJsonArray("clips");
                    for (int i = 0; i < clips.size(); i++) {
                        // Per-item fault tolerance (load-failure SHAPE fix): a single
                        // malformed clip must not abort the whole load and drop the user
                        // to a silent .bak. Skip it, record it, keep the rest.
                        try {
                            JsonObject clipObj = clips.get(i).getAsJsonObject();
                            project.getTimeline().addClip(
                                    deserializeClipObject(projectDir, clipObj));
                        } catch (Exception ex) {
                            FLog.e(TAG, "Skipping malformed clip #" + i, ex);
                            project.addLoadSkip("Video clip #" + (i + 1));
                        }
                    }
                }
                // Floating overlay-video (PiP) clips — M-COMP-2. Absent on every
                // pre-existing project; same clip deserializer as the master list.
                if (hasValue(timelineJson, "overlayClips")) {
                    JsonArray overlayArr = timelineJson.getAsJsonArray("overlayClips");
                    for (int i = 0; i < overlayArr.size(); i++) {
                        try {
                            JsonObject clipObj = overlayArr.get(i).getAsJsonObject();
                            Clip oc = deserializeClipObject(projectDir, clipObj);
                            if (oc.getLayerId() == null) {
                                // Tolerant-read (A1 fromJson lesson): an overlay clip whose
                                // layerId was lost lands on the default PiP layer instead of
                                // silently vanishing into neither list.
                                oc.setLayerId("video");
                            }
                            project.getTimeline().addOverlayClip(oc);
                        } catch (Exception ex) {
                            FLog.e(TAG, "Skipping malformed overlay (PiP) clip #" + i, ex);
                            project.addLoadSkip("Picture-in-picture clip #" + (i + 1));
                        }
                    }
                }
                // Adjustment layers — M3. Absent on every project written before them, and a
                // malformed one is skipped per-item rather than taking the load down.
                // Paths (STU-5, hidden): a malformed one is skipped, never the whole load.
                if (hasValue(timelineJson, "pathItems")) {
                    JsonArray pathArr = timelineJson.getAsJsonArray("pathItems");
                    for (int i = 0; i < pathArr.size(); i++) {
                        try {
                            com.fadcam.ui.faditor.model.path.PathItem pi =
                                    com.fadcam.ui.faditor.model.path.PathItem.fromJson(pathArr.get(i).getAsJsonObject());
                            if (pi != null) project.getTimeline().addPathItem(pi);
                        } catch (Exception ignored) {
                            // one bad path never costs the project
                        }
                    }
                }
                if (hasValue(timelineJson, "adjustmentLayers")) {
                    JsonArray adjArr = timelineJson.getAsJsonArray("adjustmentLayers");
                    for (int i = 0; i < adjArr.size(); i++) {
                        try {
                            com.fadcam.ui.faditor.model.AdjustmentLayer al =
                                    com.fadcam.ui.faditor.model.AdjustmentLayer.fromJson(
                                            adjArr.get(i).getAsJsonObject());
                            if (al == null) continue;
                            JsonObject alObj = adjArr.get(i).getAsJsonObject();
                            // STU-7 step 3: the layer's Motion Blur card (absent = none).
                            al.setRigidMotionBlurEnabled(trueFlag(alObj.get("rigidMotionBlur")));
                            readMotionBlurModes(alObj, al);
                            al.setRigidMotionShutter(readRigidMotionShutter(alObj));
                            al.setRigidMotionShutterKeys(readRigidMotionShutterKeys(alObj));
                            if (al.getLayerId().isEmpty()) {
                                // Same tolerant read as the overlay above: a layer whose lane
                                // was lost lands somewhere real rather than in neither list.
                                al.setLayerId("adjustment");
                            }
                            project.getTimeline().addAdjustmentLayer(al);
                        } catch (Exception ex) {
                            FLog.e(TAG, "Skipping malformed adjustment layer #" + i, ex);
                            project.addLoadSkip("Adjustment layer #" + (i + 1));
                        }
                    }
                }
            }

            // Restore audio clips
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                // B2: tolerant absence — every project written before this predates the field.
                // W1-P020 sound groups: tolerant absence (older projects have none).
                if (hasValue(tl, "audioGroups") && tl.get("audioGroups").isJsonObject()) {
                    project.getTimeline().getAudioGroups().copyFrom(
                            com.fadcam.ui.faditor.audio.bus.AudioGroups.fromJson(
                                    tl.getAsJsonObject("audioGroups")));
                }
                if (hasValue(tl, "beatMarks")) {   // older projects have none
                    try {
                        JsonArray beats = tl.getAsJsonArray("beatMarks");
                        long[] ms = new long[beats.size()];
                        for (int i = 0; i < ms.length; i++) ms[i] = beats.get(i).getAsLong();
                        project.getTimeline().setBeatMarks(ms, hasValue(tl, "beatBpm") ? tl.get("beatBpm").getAsFloat() : 0f);
                    } catch (Exception ex) {
                        FLog.e(TAG, "Skipping malformed beat marks", ex);
                        project.addLoadSkip("Beat marks");
                    }
                }
                if (hasValue(tl, "audioCrossfades")) {
                    JsonArray xfArr = tl.getAsJsonArray("audioCrossfades");
                    for (int i = 0; i < xfArr.size(); i++) {
                        try {
                            JsonObject xj = xfArr.get(i).getAsJsonObject();
                            com.fadcam.ui.faditor.model.AudioCrossfade x =
                                    new com.fadcam.ui.faditor.model.AudioCrossfade(
                                            xj.get("id").getAsString(),
                                            xj.get("lowerLaneId").getAsString(),
                                            xj.get("startMs").getAsLong(),
                                            xj.get("endMs").getAsLong());
                            if (hasValue(xj, "toLaneAbove")) x.setToLaneAbove(xj.get("toLaneAbove").getAsBoolean());
                            if (hasValue(xj, "colorRgb")) x.setColorRgb(xj.get("colorRgb").getAsInt());
                            project.getTimeline().addAudioCrossfade(x);
                        } catch (Exception ex) {
                            FLog.e(TAG, "Skipping malformed audio cross-fade #" + i, ex);
                            project.addLoadSkip("Audio cross-fade #" + (i + 1));
                        }
                    }
                }
                if (hasValue(tl, "audioClips")) {
                    JsonArray audioArr = tl.getAsJsonArray("audioClips");
                    java.util.Map<String, int[]> waves = new java.util.HashMap<>();
                    for (int i = 0; i < audioArr.size(); i++) {
                      // Per-item fault tolerance (load-failure SHAPE fix).
                      try {
                        JsonObject acObj = audioArr.get(i).getAsJsonObject();
                        Uri acUri = fromStorageUri(projectDir, acObj.get("sourceUri").getAsString());
                        long acDuration = acObj.get("sourceDurationMs").getAsLong();
                        // Keep the saved id (it was written but never read, so every load
                        // re-minted all audio ids). A file with no id, or one repeating an id
                        // already loaded, gets a fresh one: two clips must never share an id.
                        String acId = hasValue(acObj, "id") ? acObj.get("id").getAsString() : null;
                        if (acId != null) {
                            for (AudioClip prior : project.getTimeline().getAudioClips()) {
                                if (acId.equals(prior.getId())) { acId = null; break; }
                            }
                        }
                        AudioClip ac = acId != null
                                ? new AudioClip(acId, acUri, acDuration)
                                : new AudioClip(acUri, acDuration);
                        ac.setInPointMs(acObj.get("inPointMs").getAsLong());
                        ac.setOutPointMs(acObj.get("outPointMs").getAsLong());
                        if (hasValue(acObj, "offsetMs")) {
                            ac.setOffsetMs(acObj.get("offsetMs").getAsLong());
                        }
                        if (hasValue(acObj, "layerId") && !acObj.get("layerId").isJsonNull()) {
                            ac.setLayerId(acObj.get("layerId").getAsString()); // audit 1.3
                        }
                        if (hasValue(acObj, "volumeLevel")) {
                            ac.setVolumeLevel(acObj.get("volumeLevel").getAsFloat());
                        }
                        // A5 pan. Absent in every project saved before this fix, and the
                        // guard leaves those centred -- which is what they sounded like.
                        if (hasValue(acObj, "pan")) {
                            ac.setPan(acObj.get("pan").getAsFloat());
                        }
                        if (hasValue(acObj, "muted")) {
                            ac.setMuted(acObj.get("muted").getAsBoolean());
                        }
                        // Per-clip speed — tolerant absence = 1.0 (every older project).
                        if (hasValue(acObj, "speed")) {
                            ac.setSpeed(acObj.get("speed").getAsFloat());
                        }
                        // Per-clip voice-chain opt-in — tolerant absence = false.
                        if (hasValue(acObj, "voiceFx")) {
                            ac.setVoiceFxEnabled(acObj.get("voiceFx").getAsBoolean());
                        }
                        if (hasValue(acObj, "audioFx") && acObj.get("audioFx").isJsonObject()) {
                            com.fadcam.ui.faditor.audio.fx.AudioFxStack afx =
                                    com.fadcam.ui.faditor.audio.fx.AudioFxStack.fromJson(
                                            acObj.getAsJsonObject("audioFx"));
                            if (!afx.isEmpty()) ac.setAudioFx(afx);
                        }
                        if (hasValue(acObj, "label")) {
                            ac.setLabel(acObj.get("label").getAsString());
                        }
                        if (hasValue(acObj, "volumeKeyframes")) {
                            JsonArray kfArr = acObj.getAsJsonArray("volumeKeyframes");
                            List<AudioClip.VolumeKeyframe> kfs = new ArrayList<>();
                            for (int j = 0; j < kfArr.size(); j++) {
                                JsonObject kfObj = kfArr.get(j).getAsJsonObject();
                                kfs.add(new AudioClip.VolumeKeyframe(
                                        kfObj.get("t").getAsLong(),
                                        kfObj.get("v").getAsFloat()));
                            }
                            ac.setVolumeKeyframes(kfs);
                            // B1.Q migration: keys saved before the multiplier ruling are
                            // ABSOLUTE — divide by this clip's level once, on load, so a
                            // project saved yesterday does not come back quieter today.
                            // (volumeLevel was read above, so the base is final here.)
                            if (!acObj.has("envMul") || acObj.get("envMul").isJsonNull()
                                    || !acObj.get("envMul").getAsBoolean()) {
                                ac.setEnvelopeMultiplier(false);
                                ac.migrateLegacyAbsoluteEnvelope();
                            }
                        }
                        // C2.U baked-source bookkeeping — tolerant absence = original source.
                        if (hasValue(acObj, "bakedFromUri")) {
                            ac.setBakedFrom(acObj.get("bakedFromUri").getAsString(),
                                    hasValue(acObj, "bakedFromFile")
                                            ? acObj.get("bakedFromFile").getAsString() : null);
                        }
                        if (hasValue(acObj, "parkedBakeFile")) ac.setParkedBakeFile(acObj.get("parkedBakeFile").getAsString());
                        readPanShape(acObj, ac);
                        if (hasValue(acObj, "bakeKind")) ac.setBakeKind(acObj.get("bakeKind").getAsString());
                        if (hasValue(acObj, "waveform")) {
                            JsonArray wfArr = acObj.getAsJsonArray("waveform");
                            int[] waveform = new int[wfArr.size()];
                            for (int j = 0; j < wfArr.size(); j++) {
                                waveform[j] = wfArr.get(j).getAsInt();
                            }
                            for (int[] w : waves.values()) {   // saved before pieces shared it
                                if (java.util.Arrays.equals(w, waveform)) { waveform = w; break; }
                            }
                            ac.setWaveform(waveform);
                            if (hasValue(acObj, "id")) waves.putIfAbsent(acObj.get("id").getAsString(), waveform);
                        } else if (hasValue(acObj, "waveformOf")) {
                            ac.setWaveform(waves.get(acObj.get("waveformOf").getAsString()));
                        }
                        // Restore transcripts + caption settings
                        if (hasValue(acObj, "transcripts")) {
                            JsonArray versionsArr = acObj.getAsJsonArray("transcripts");
                            for (int v = 0; v < versionsArr.size(); v++) {
                                JsonObject vj = versionsArr.get(v).getAsJsonObject();
                                // The pieces of one recording share its words, read once.
                                ac.addTranscript(soundWords.of(vj, () -> {
                                com.fadcam.ui.faditor.transcript.Transcript tr =
                                        parseWordsArray(vj.getAsJsonArray("words"));
                                if (hasValue(vj, "chapters") && vj.get("chapters").isJsonObject()) {
                                    com.google.gson.JsonObject ch = vj.getAsJsonObject("chapters");
                                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : ch.entrySet()) {
                                        try { int k = Integer.parseInt(e.getKey()); if (e.getValue().isJsonPrimitive()) tr.chapterTitles.put(k, e.getValue().getAsString()); } catch (Exception ignored) {}
                                    }
                                }
                                if (hasValue(vj, "speakers") && vj.get("speakers").isJsonObject()) {
                                    com.google.gson.JsonObject sp = vj.getAsJsonObject("speakers");
                                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : sp.entrySet()) {
                                        try { int k = Integer.parseInt(e.getKey()); if (e.getValue().isJsonPrimitive()) tr.paragraphSpeakers.put(k, e.getValue().getAsString()); } catch (Exception ignored) {}
                                    }
                                }
                                String id = vj.has("id") ? vj.get("id").getAsString()
                                        : java.util.UUID.randomUUID().toString();
                                String label = hasValue(vj, "label") ? vj.get("label").getAsString()
                                        : "Transcript";
                                String engine = hasValue(vj, "engine") ? vj.get("engine").getAsString()
                                        : "vosk";
                                return new com.fadcam.ui.faditor.transcript.NamedTranscript(id, label, engine, tr);
                                }));
                            }
                            if (hasValue(acObj, "activeTranscript")) {
                                ac.setActiveTranscriptIndex(
                                        acObj.get("activeTranscript").getAsInt());
                            }
                        }
                        if (hasValue(acObj, "captionsEnabled")) {
                            ac.setCaptionsEnabled(
                                    acObj.get("captionsEnabled").getAsBoolean());
                        }
                        if (hasValue(acObj, "captionStyleId")) {
                            ac.setCaptionStyleId(
                                    acObj.get("captionStyleId").getAsString());
                        }
                        if (hasValue(acObj, "captionCenterX") && hasValue(acObj, "captionCenterY")) {
                            ac.setCaptionCenter(
                                    acObj.get("captionCenterX").getAsFloat(),
                                    acObj.get("captionCenterY").getAsFloat());
                        }
                        // Audit 2.2. Tolerant like every other read: absent (every project
                        // written before this) keeps AudioClip's 0.060f default, which is
                        // exactly the value those projects were being reset to anyway.
                        if (hasValue(acObj, "captionAnimPreset")) {
                            ac.setCaptionAnimPreset(acObj.get("captionAnimPreset").getAsString());
                        }
                        if (hasValue(acObj, "captionAnimGranularity")) {
                            ac.setCaptionAnimGranularity(acObj.get("captionAnimGranularity").getAsString());
                        }
                        if (hasValue(acObj, "captionAnimInPct") || hasValue(acObj, "captionAnimOutPct")) {
                            ac.setCaptionAnimZones(
                                    hasValue(acObj, "captionAnimInPct")
                                            ? acObj.get("captionAnimInPct").getAsFloat() : 0f,
                                    hasValue(acObj, "captionAnimOutPct")
                                            ? acObj.get("captionAnimOutPct").getAsFloat() : 0f);
                        }
                        if (hasValue(acObj, "captionSizeFraction")) {
                            ac.setCaptionSizeFraction(
                                    acObj.get("captionSizeFraction").getAsFloat());
                        }
                        if (hasValue(acObj, "captionBindings")) {
                            JsonArray arr = acObj.getAsJsonArray("captionBindings");
                            java.util.List<AudioClip.CaptionBinding> bindings = new java.util.ArrayList<>();
                            for (int ci = 0; ci < arr.size() && bindings.size() < AudioClip.MAX_CAPTION_BINDINGS; ci++) {
                                JsonObject bj = arr.get(ci).getAsJsonObject();
                                AudioClip.CaptionBinding b = new AudioClip.CaptionBinding();
                                if (hasValue(bj, "transcriptId")) b.transcriptId = bj.get("transcriptId").getAsString();
                                if (hasValue(bj, "styleId")) b.styleId = bj.get("styleId").getAsString();
                                if (hasValue(bj, "enabled")) b.enabled = bj.get("enabled").getAsBoolean();
                                if (hasValue(bj, "centerX")) b.centerX = bj.get("centerX").getAsFloat();
                                if (hasValue(bj, "centerY")) b.centerY = bj.get("centerY").getAsFloat();
                                if (hasValue(bj, "sizeFraction")) b.sizeFraction = bj.get("sizeFraction").getAsFloat();
                                if (hasValue(bj, "label")) b.label = bj.get("label").getAsString();
                                if (hasValue(bj, "fadeInMs")) b.fadeInMs = bj.get("fadeInMs").getAsLong();
                                if (hasValue(bj, "fadeOutMs")) b.fadeOutMs = bj.get("fadeOutMs").getAsLong();
                                if (hasValue(bj, "boxW")) b.boxWidthFraction = bj.get("boxW").getAsFloat();
                                if (hasValue(bj, "anchor")) b.anchor = bj.get("anchor").getAsInt();
                                if (hasValue(bj, "justify")) b.justify = bj.get("justify").getAsInt();
                                bindings.add(b);
                            }
                            ac.setCaptionBindings(bindings);
                        } else {
                            int ai = ac.getActiveTranscriptIndex();
                            java.util.List<com.fadcam.ui.faditor.transcript.NamedTranscript> tlist = ac.getTranscripts();
                            if (ai >= 0 && ai < tlist.size()) {
                                String tid = tlist.get(ai).id;
                                String sid = hasValue(acObj, "captionStyleId") ? acObj.get("captionStyleId").getAsString() : "pop";
                                boolean en = hasValue(acObj, "captionsEnabled") && acObj.get("captionsEnabled").getAsBoolean();
                                float cx = hasValue(acObj, "captionCenterX") ? acObj.get("captionCenterX").getAsFloat() : 0.5f;
                                float cy = hasValue(acObj, "captionCenterY") ? acObj.get("captionCenterY").getAsFloat() : 0.82f;
                                float sz = hasValue(acObj, "captionSizeFraction") ? acObj.get("captionSizeFraction").getAsFloat() : 0.06f;
                                AudioClip.CaptionBinding synth = new AudioClip.CaptionBinding(tid, sid, en, cx, cy, sz, "Captions");
                                java.util.List<AudioClip.CaptionBinding> one = new java.util.ArrayList<>();
                                one.add(synth);
                                ac.setCaptionBindings(one);
                            }
                        }
                        // §4.5 per-object lock (tolerant: absent = false).
                        if (hasValue(acObj, "objLocked")) ac.setLocked(acObj.get("objLocked").getAsBoolean());
                        if (hasValue(acObj, "freeOfFilm")) ac.setFreeOfFilm(acObj.get("freeOfFilm").getAsBoolean());
                        // D10: tolerant absence — every existing project predates this field.
                        if (hasValue(acObj, "removedSpans")) {
                            JsonArray spans = acObj.getAsJsonArray("removedSpans");
                            java.util.List<long[]> list = new java.util.ArrayList<>();
                            for (int s = 0; s < spans.size(); s++) {
                                JsonArray pair = spans.get(s).getAsJsonArray();
                                list.add(new long[]{pair.get(0).getAsLong(), pair.get(1).getAsLong()});
                            }
                            ac.setRemovedSpans(list);
                        }
                        project.getTimeline().addAudioClip(ac, false);
                      } catch (Exception ex) {
                        FLog.e(TAG, "Skipping malformed audio clip #" + i, ex);
                        project.addLoadSkip("Audio track #" + (i + 1));
                      }
                    }
                }
            }

            // Restore text overlays
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (hasValue(tl, "textOverlays")) {
                    JsonArray ovArr = tl.getAsJsonArray("textOverlays");
                    for (int i = 0; i < ovArr.size(); i++) {
                      // Per-item fault tolerance (load-failure SHAPE fix). This is the
                      // exact site the repro hits: a text overlay with sizeFraction:null
                      // used to throw here (getAsFloat), abort the whole load, and drop
                      // the user to a silent .bak. Now it skips this one overlay only.
                      try {
                        JsonObject oObj = ovArr.get(i).getAsJsonObject();
                        com.fadcam.ui.faditor.model.TextOverlayItem o =
                                new com.fadcam.ui.faditor.model.TextOverlayItem(
                                        oObj.get("id").getAsString(),
                                        oObj.get("text").getAsString(),
                                        oObj.get("colorInt").getAsInt(),
                                        oObj.get("centerX").getAsFloat(),
                                        oObj.get("centerY").getAsFloat(),
                                        oObj.get("sizeFraction").getAsFloat(),
                                        hasValue(oObj, "rotationDeg")
                                                ? oObj.get("rotationDeg").getAsFloat() : 0f);
                        if (hasValue(oObj, "name")) o.setName(oObj.get("name").getAsString());
                        if (hasValue(oObj, "fontFamily")) {
                            String ff = oObj.get("fontFamily").getAsString();
                            // Resolve project://fonts/... back to file: absolute
                            if (ff.startsWith(AssetResolver.PROJECT_URI_PREFIX)) {
                                File f = new File(projectDir, ff.substring(AssetResolver.PROJECT_URI_PREFIX.length()));
                                ff = "file:" + f.getAbsolutePath();
                            }
                            o.setFontFamily(ff);
                        }
                        if (hasValue(oObj, "fx")) {
                            try {
                                o.setFx(com.fadcam.ui.faditor.fx.FxStack.fromJson(
                                        oObj.getAsJsonObject("fx")));
                            } catch (Exception ignored) {
                                // Tolerant read: a malformed stack costs the EFFECTS, not the
                                // overlay -- losing someone's caption over a bad effect would
                                // be a wildly disproportionate failure.
                            }
                        }
                        if (hasValue(oObj, "imageUri")) {
                            o.setImageUri(fromStorageUri(projectDir,
                                    oObj.get("imageUri").getAsString()).toString());
                        }
                        if (hasValue(oObj, "layerId") && !oObj.get("layerId").isJsonNull()) {
                            o.setLayerId(oObj.get("layerId").getAsString()); // audit 1.3
                        }
                        long startMs = hasValue(oObj, "startMs") ? oObj.get("startMs").getAsLong() : 0;
                        long endMs = hasValue(oObj, "endMs")
                                ? oObj.get("endMs").getAsLong() : Long.MAX_VALUE;
                        o.placeTimeRange(startMs, endMs);
                        // Entrance/exit animation. Guarded reads with the model's own defaults,
                        // so a project written before this existed loads as NONE/BLOCK/0/0 — the
                        // off state — rather than needing a migration.
                        // Rider attachment. A DANGLING host id (its clip was deleted by a build
                        // that did not know about anchors) is read as-is and resolved at use time
                        // rather than dropped here — the orphan decision belongs to §4A's prompt,
                        // and silently detaching on load would answer it without asking.
                        if (oObj.has("spaceLink") && oObj.get("spaceLink").isJsonObject()) {
                            o.setSpaceLink(com.fadcam.ui.faditor.model.SpaceLink.fromJson(
                                    oObj.getAsJsonObject("spaceLink")));
                        }
                        if (hasValue(oObj, "hostClipId")) {
                            o.setHostAnchor(oObj.get("hostClipId").getAsString(),
                                    hasValue(oObj, "hostOffsetMs")
                                            ? oObj.get("hostOffsetMs").getAsLong() : 0L);
                        }
                        if (hasValue(oObj, "textAnimPreset")) {
                            o.setTextAnimPreset(oObj.get("textAnimPreset").getAsString());
                        }
                        if (hasValue(oObj, "textLook")) {
                            try {
                                o.setTextLook(cc.joycreator.textlab.TitleLook.fromJson(oObj.get("textLook")));
                            } catch (Exception ignored) {
                                // Tolerant: lose the look, keep the title (its words stay as plain text).
                            }
                        }
                        if (hasValue(oObj, "textAnimGranularity")) {
                            o.setTextAnimGranularity(oObj.get("textAnimGranularity").getAsString());
                        }
                        // No else: missing inherits the model default (LETTER since 2026-09-22).
                        // Owner's ruling: sole user, never authored BLOCK, everything per-letter.
                        if (hasValue(oObj, "textAnimInPct") || hasValue(oObj, "textAnimOutPct")) {
                            o.setTextAnimZonePct(
                                    hasValue(oObj, "textAnimInPct")
                                            ? oObj.get("textAnimInPct").getAsFloat() : 0f,
                                    hasValue(oObj, "textAnimOutPct")
                                            ? oObj.get("textAnimOutPct").getAsFloat() : 0f);
                        }
                        // Motion-range window (SPEC_TEXT_DRAWER follow-up, 2026-08-08) — the
                        // [startMs, endMs) window the entrance/exit zones evaluate against. Both
                        // keys must be present; a lone one would leave the model half-set, and
                        // hasMotionRange() already guards every consumer.
                        if (hasValue(oObj, "motionStartMs") && hasValue(oObj, "motionEndMs")) {
                            o.setMotionRange(oObj.get("motionStartMs").getAsLong(),
                                    oObj.get("motionEndMs").getAsLong());
                        }
                        if (hasValue(oObj, "strokeColorInt")) o.setStrokeColorInt(oObj.get("strokeColorInt").getAsInt());
                        if (hasValue(oObj, "strokeWidthPx")) o.setStrokeWidthPx(oObj.get("strokeWidthPx").getAsFloat());
                        if (hasValue(oObj, "shadowColorInt")) o.setShadowColorInt(oObj.get("shadowColorInt").getAsInt());
                        if (hasValue(oObj, "shadowRadiusPx")) o.setShadowRadiusPx(oObj.get("shadowRadiusPx").getAsFloat());
                        if (hasValue(oObj, "glowColorInt")) o.setGlowColorInt(oObj.get("glowColorInt").getAsInt());
                        if (hasValue(oObj, "glowRadiusPx")) o.setGlowRadiusPx(oObj.get("glowRadiusPx").getAsFloat());
                        if (hasValue(oObj, "backgroundColorInt")) o.setBackgroundColorInt(oObj.get("backgroundColorInt").getAsInt());
                        if (hasValue(oObj, "opacity")) o.setOpacity(oObj.get("opacity").getAsFloat());
                        // Image-overlay drawer state (M-IMG-1). Tolerant defaults mirror the
                        // model so a project written before these keys load exactly as it
                        // always did.
                        if (hasValue(oObj, "passThrough")) o.setPassThrough(oObj.get("passThrough").getAsBoolean());
                        if (hasValue(oObj, "rigidMotionBlur")) {
                            o.setRigidMotionBlurEnabled(oObj.get("rigidMotionBlur").getAsBoolean());
                        }
                        readMotionBlurModes(oObj, o);
                        o.setRigidMotionShutter(readRigidMotionShutter(oObj));
                        o.setRigidMotionShutterKeys(readRigidMotionShutterKeys(oObj));
                        if (hasValue(oObj, "scaleLinked")) o.setScaleLinked(oObj.get("scaleLinked").getAsBoolean());
                        // SPEC B rotation pivot — TOLERANT: absent keys are the centre pivot,
                        // so a project written before this loads and renders exactly as it
                        // always did. Both keys must be present; a lone one would leave the
                        // pivot half-set, the same contract motionStartMs/motionEndMs use.
                        if (hasValue(oObj, "pivotX") && hasValue(oObj, "pivotY")) {
                            o.setRotationPivot(oObj.get("pivotX").getAsFloat(),
                                    oObj.get("pivotY").getAsFloat());
                        }
                        if (hasValue(oObj, "scaleX")) o.setScaleX(oObj.get("scaleX").getAsFloat());
                        if (hasValue(oObj, "scaleY")) o.setScaleY(oObj.get("scaleY").getAsFloat());
                        // SPEC G mirror — tolerant: absent keys are unmirrored, so a project
                        // written before this loads and renders exactly as it always did.
                        if (hasValue(oObj, "flipH")) o.setFlipH(oObj.get("flipH").getAsBoolean());
                        if (hasValue(oObj, "flipV")) o.setFlipV(oObj.get("flipV").getAsBoolean());
                        // Corner pin — TOLERANT, and that is the whole contract: an absent key is
                        // zero, zero is undistorted, so a project written before corner pin
                        // existed loads and renders exactly as it always did. Nothing here can
                        // fail on old JSON because nothing here is required.
                        for (int pc = 0; pc < 4; pc++) {
                            for (int pa = 0; pa < 2; pa++) {
                                String pk = com.fadcam.ui.faditor.model.CornerPin
                                        .jsonKeyFor(pc, pa);
                                if (hasValue(oObj, pk)) {
                                    o.setCornerPin(pc, pa, oObj.get(pk).getAsFloat());
                                }
                            }
                        }
                        if (hasValue(oObj, "overlayBlendMode")) o.setOverlayBlendMode(oObj.get("overlayBlendMode").getAsString());
                        if (hasValue(oObj, "compositing")) {
                            try {
                                o.setCompositing(com.fadcam.ui.faditor.model.CompositingSpec.fromJson(
                                        oObj.getAsJsonObject("compositing")));
                            } catch (Exception ignored) {
                                // Tolerant: lose the masks, keep the overlay.
                            }
                        }
                        // SPEC E mesh: tolerant like everything else here. Absent = no bend (every
                        // pre-mesh overlay). Wrong arity / unknown topology / malformed = drop the
                        // bend, keep the overlay (MeshWarpSpec.fromJson already enforces per-pose
                        // tolerance; null = drop). Text reads its bend too since 2026-09-24 (see
                        // the writer): text bends, and both renderers draw it.
                        if (hasValue(oObj, "mesh")) {
                            try {
                                if (oObj.get("mesh").isJsonObject()) {
                                    com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec ms =
                                            com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec.fromJson(
                                                    oObj.getAsJsonObject("mesh"));
                                    if (ms != null) o.setMesh(ms);
                                }
                            } catch (Exception ignored) {
                                // Tolerant: lose the bend, keep the overlay.
                            }
                        }
                        // The rig rides beside the mesh and is just as tolerant. A bone whose
                        // ends are not real pins is dropped by PuppetRigJson rather than trusted,
                        // because a rig missing one bone is recoverable and a crash on open is not.
                        if (hasValue(oObj, "puppet")) {
                            try {
                                if (o.isImage() && oObj.get("puppet").isJsonObject()) {
                                    com.fadcam.ui.faditor.puppet.PuppetRig pr =
                                            com.fadcam.ui.faditor.puppet.PuppetRigJson.fromJson(
                                                    oObj.getAsJsonObject("puppet"));
                                    if (pr != null) o.setPuppet(pr);
                                }
                            } catch (Exception ignored) {
                                // Tolerant: lose the rig, keep the overlay.
                            }
                        }
                        if (hasValue(oObj, "keyframes")) {
                            JsonObject tracksJson = oObj.getAsJsonObject("keyframes");
                            for (java.util.Map.Entry<String, JsonElement> e
                                    : tracksJson.entrySet()) {
                                com.fadcam.ui.faditor.keyframe.KeyframeTrack tr =
                                        o.getKeyframes().getOrCreate(e.getKey());
                                JsonArray kfArr = e.getValue().getAsJsonArray();
                                for (int k = 0; k < kfArr.size(); k++) {
                                    JsonObject kj = kfArr.get(k).getAsJsonObject();
                                    tr.put(kj.get("t").getAsLong(), kj.get("v").getAsFloat(),
                                            com.fadcam.ui.faditor.keyframe.Easing.fromName(
                                                    kj.get("e").getAsString()));
                                    if (kj.has("p") && kj.get("p").getAsBoolean()) {
                                        for (com.fadcam.ui.faditor.keyframe.Keyframe kk : tr.keyframes) {
                                            if (kk.timeMs == kj.get("t").getAsLong()) { kk.presetOwned = true; break; }
                                        }
                                    }
                                }
                            }
                        }
                        if (hasValue(oObj, "imageAnimPreset")) {
                            try {
                                JsonObject pj = oObj.getAsJsonObject("imageAnimPreset");
                                com.fadcam.ui.faditor.model.ImageAnimPreset preset = new com.fadcam.ui.faditor.model.ImageAnimPreset();
                                preset.kind = com.fadcam.ui.faditor.model.ImageAnimPreset.kindFromName(hasValue(pj,"kind") ? pj.get("kind").getAsString() : null);
                                if (hasValue(pj,"zx")) preset.zoomCenterX = pj.get("zx").getAsFloat();
                                if (hasValue(pj,"zy")) preset.zoomCenterY = pj.get("zy").getAsFloat();
                                if (hasValue(pj,"zs")) preset.zoomRegionScale = pj.get("zs").getAsFloat();
                                if (hasValue(pj,"rot")) preset.rotationDelta = pj.get("rot").getAsFloat();
                                o.setImageAnimPreset(preset);
                            } catch (Exception ignored) {}
                        }
                        if (hasValue(oObj, "imageFadeInMs")) o.setImageFadeInMs(oObj.get("imageFadeInMs").getAsLong());
                        if (hasValue(oObj, "imageFadeOutMs")) o.setImageFadeOutMs(oObj.get("imageFadeOutMs").getAsLong());
                        if (hasValue(oObj, "generatedSource")) {
                            o.setGeneratedSource(deserializeGeneratedSource(
                                    oObj.getAsJsonObject("generatedSource")));
                        }
                        if (oObj.has("doc") && oObj.get("doc").isJsonObject()) {
                            o.setDocObject(com.fadcam.ui.faditor.model.DocObject.fromJson(oObj.getAsJsonObject("doc")));
                        }
                        if (oObj.has("wiki") && oObj.get("wiki").isJsonObject()) {
                            o.setWikiSource(cc.joycreator.wiki.WikiSource.fromJson(oObj.getAsJsonObject("wiki")));
                        }
                        // §4.5 per-object eye/lock (tolerant: absent = false).
                        if (hasValue(oObj, "objHidden")) o.setHidden(oObj.get("objHidden").getAsBoolean());
                        if (hasValue(oObj, "proxy")) o.setProxy(oObj.get("proxy").getAsBoolean());
                        if (hasValue(oObj, "imageAspect")) o.setImageAspect(oObj.get("imageAspect").getAsFloat());
                        if (hasValue(oObj, "textAlign")) o.setTextAlign(oObj.get("textAlign").getAsString());
                        if (hasValue(oObj, "wrapEm")) o.setWrapEm(oObj.get("wrapEm").getAsFloat());
                        if (hasValue(oObj, "fitWidth")) o.setFitWidth(oObj.get("fitWidth").getAsBoolean());
                        // (see the writer) Tolerant: a value that cannot be read loses that style, never the title.
                        try {
                            if (hasValue(oObj, "bold")) o.setBold(oObj.get("bold").getAsBoolean());
                            if (hasValue(oObj, "italic")) o.setItalic(oObj.get("italic").getAsBoolean());
                            if (hasValue(oObj, "underline")) o.setUnderline(oObj.get("underline").getAsBoolean());
                            if (hasValue(oObj, "textCase")) o.setTextCase(oObj.get("textCase").getAsString());
                            if (hasValue(oObj, "shadowAngleDeg")) o.setShadowAngleDeg(oObj.get("shadowAngleDeg").getAsFloat());
                            if (hasValue(oObj, "shadowDistancePx")) o.setShadowDistancePx(oObj.get("shadowDistancePx").getAsFloat());
                        } catch (Exception ignored) {
                            // keep the title with whatever styles were read
                        }
                        if (hasValue(oObj, "objLocked")) o.setLocked(oObj.get("objLocked").getAsBoolean());
                        o.setTimerSpec(deserializeTimerSpec(oObj)); // absent = ordinary text
                        // W5-2 rich text spans (§3.8). Tolerant per-span read: a malformed
                        // span costs only that span's formatting, and out-of-range spans are
                        // re-clamped by the resolver's normalize at use time.
                        if (hasValue(oObj, "styleSpans")) {
                            try {
                                JsonArray spansArr = oObj.getAsJsonArray("styleSpans");
                                java.util.List<StyleSpan> spans = new java.util.ArrayList<>();
                                for (int s = 0; s < spansArr.size(); s++) {
                                    StyleSpan span = StyleSpan.fromJson(
                                            spansArr.get(s).getAsJsonObject());
                                    // Resolve project:// fonts back to file:
                                    if (span.fontFamily != null && span.fontFamily.startsWith(AssetResolver.PROJECT_URI_PREFIX)) {
                                        File f = new File(projectDir, span.fontFamily.substring(AssetResolver.PROJECT_URI_PREFIX.length()));
                                        span.fontFamily = "file:" + f.getAbsolutePath();
                                    }
                                    spans.add(span);
                                }
                                o.setStyleSpans(spans);
                            } catch (Exception ignored) {
                                // Tolerant: lose the formatting, keep the overlay + text.
                            }
                        }
                        project.getTimeline().addTextOverlay(o);
                      } catch (Exception ex) {
                        FLog.e(TAG, "Skipping malformed text overlay #" + i, ex);
                        project.addLoadSkip("Text overlay #" + (i + 1));
                      }
                    }
                }
            }

            // Restore waveform visualizer overlays (schema v7)
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (hasValue(tl, "waveformOverlays")) {
                    JsonArray wfArr = tl.getAsJsonArray("waveformOverlays");
                    for (int i = 0; i < wfArr.size(); i++) {
                      // Per-item fault tolerance (load-failure SHAPE fix).
                      try {
                        JsonObject wj = wfArr.get(i).getAsJsonObject();
                        String id = wj.has("id") ? wj.get("id").getAsString()
                                : java.util.UUID.randomUUID().toString();
                        String styleId = hasValue(wj, "styleId") ? wj.get("styleId").getAsString() : "neon_bars";
                        com.fadcam.ui.faditor.model.WaveformOverlayInstance wo =
                                new com.fadcam.ui.faditor.model.WaveformOverlayInstance(id, styleId);
                        if (hasValue(wj, "name")) wo.setName(wj.get("name").getAsString());
                        if (hasValue(wj, "audioSourceRef")) {
                            wo.setAudioSourceRef(wj.get("audioSourceRef").getAsString());
                        }
                        long startMs = hasValue(wj, "startMs") ? wj.get("startMs").getAsLong() : 0;
                        long endMs = hasValue(wj, "endMs") ? wj.get("endMs").getAsLong() : Long.MAX_VALUE;
                        wo.setTimeRange(startMs, endMs);
                        if (hasValue(wj, "centerX") && hasValue(wj, "centerY")) {
                            wo.setCenter(wj.get("centerX").getAsFloat(), wj.get("centerY").getAsFloat());
                        }
                        if (hasValue(wj, "widthFraction") && hasValue(wj, "heightFraction")) {
                            wo.setSize(wj.get("widthFraction").getAsFloat(),
                                    wj.get("heightFraction").getAsFloat());
                        }
                        if (hasValue(wj, "rotationDeg")) {
                            wo.setRotationDeg(wj.get("rotationDeg").getAsFloat());
                        }
                        if (wj.has("keyframes") && wj.get("keyframes").isJsonObject()) {
                            for (java.util.Map.Entry<String, JsonElement> ke
                                    : wj.getAsJsonObject("keyframes").entrySet()) {
                                if (!ke.getValue().isJsonArray()) continue;
                                com.fadcam.ui.faditor.keyframe.KeyframeTrack tr =
                                        wo.getKeyframes().getOrCreate(ke.getKey());
                                for (JsonElement el : ke.getValue().getAsJsonArray()) {
                                    JsonObject kj = el.getAsJsonObject();
                                    tr.put(kj.get("t").getAsLong(), kj.get("v").getAsFloat(),
                                            com.fadcam.ui.faditor.keyframe.Easing.fromName(
                                                    kj.get("e").getAsString()));
                                }
                            }
                        }
                        if (wj.has("spaceLink") && wj.get("spaceLink").isJsonObject()) {
                            wo.setSpaceLink(com.fadcam.ui.faditor.model.SpaceLink.fromJson(
                                    wj.getAsJsonObject("spaceLink")));
                        }
                        if (hasValue(wj, "justify")) wo.setJustify(wj.get("justify").getAsInt());
                        if (hasValue(wj, "dataMode")) wo.setDataMode(wj.get("dataMode").getAsInt());
                        if (hasValue(wj, "hMirror")) wo.setHorizontalMirror(wj.get("hMirror").getAsBoolean());
                        if (hasValue(wj, "centerMode")) wo.setCenterMode(wj.get("centerMode").getAsInt());
                        if (hasValue(wj, "renderMode")) wo.setRenderMode(wj.get("renderMode").getAsInt());
                        if (hasValue(wj, "radialRingSize")) wo.setRadialRingSize(wj.get("radialRingSize").getAsFloat());
                        if (hasValue(wj, "freqLowHz")) wo.setFrequencyRangeLowHz(wj.get("freqLowHz").getAsInt());
                        if (hasValue(wj, "freqHighHz")) wo.setFrequencyRangeHighHz(wj.get("freqHighHz").getAsInt());
                        if (hasValue(wj, "bandCount")) wo.setBandCountOverride(wj.get("bandCount").getAsInt());
                        if (hasValue(wj, "barWidthDp")) wo.setBarWidthOverrideDp(wj.get("barWidthDp").getAsFloat());
                        if (hasValue(wj, "barGapDp")) wo.setBarGapOverrideDp(wj.get("barGapDp").getAsFloat());
                        if (hasValue(wj, "colorOverride")) wo.setColorOverride(wj.get("colorOverride").getAsString());
                        if (hasValue(wj, "sensitivity")) wo.setSensitivityOverride(wj.get("sensitivity").getAsFloat());
                        // FADE_KNOBS §2.5 (tolerant, absent = 0)
                        if (hasValue(wj, "fadeInMs")) wo.setFadeInMs(wj.get("fadeInMs").getAsLong());
                        if (hasValue(wj, "fadeOutMs")) wo.setFadeOutMs(wj.get("fadeOutMs").getAsLong());
                        if (hasValue(wj, "gradStart") && hasValue(wj, "gradEnd")) {
                            wo.setGradientOverride(wj.get("gradStart").getAsString(),
                                    wj.get("gradEnd").getAsString());
                        }
                        // SPEC_VIZ_ENGINE §4 (Layers UI lane): tolerant read, absent = null.
                        if (hasValue(wj, "customStyleJson") && !wj.get("customStyleJson").isJsonNull()) {
                            wo.setCustomStyleJson(wj.get("customStyleJson").getAsString());
                        }
                        // VisLab look (tolerant read, absent = classic style).
                        if (hasValue(wj, "visLook") && !wj.get("visLook").isJsonNull()) {
                            wo.setVisLook(wj.get("visLook").getAsString());
                        }
                        if (hasValue(wj, "visBrand") && !wj.get("visBrand").isJsonNull()) wo.setVisBrand(wj.get("visBrand").getAsString());
                        if (wj.has("vis") && wj.get("vis").isJsonObject()) {
                            wo.getVisKeys().readJson(wj.getAsJsonObject("vis"));
                        }
                        // Look layers following other objects (R8, tolerant read, absent = none).
                        if (wj.has("visFollow") && wj.get("visFollow").isJsonObject()) {
                            for (java.util.Map.Entry<String, JsonElement> e
                                    : wj.getAsJsonObject("visFollow").entrySet()) {
                                if (e.getValue().isJsonPrimitive()) {
                                    wo.getVisFollow().put(e.getKey(), e.getValue().getAsString());
                                }
                            }
                        }
                        if (wj.has("visFollowBase") && wj.get("visFollowBase").isJsonObject()) {
                            for (java.util.Map.Entry<String, JsonElement> e
                                    : wj.getAsJsonObject("visFollowBase").entrySet()) {
                                if (e.getValue().isJsonPrimitive()) {
                                    wo.getVisFollowBase().put(e.getKey(), e.getValue().getAsString());
                                }
                            }
                        }
                        if (wj.has("visFollowParts") && wj.get("visFollowParts").isJsonObject()) {
                            for (java.util.Map.Entry<String, JsonElement> e
                                    : wj.getAsJsonObject("visFollowParts").entrySet()) {
                                if (e.getValue().isJsonPrimitive()) {
                                    wo.getVisFollowParts().put(e.getKey(), e.getValue().getAsString());
                                }
                            }
                        }
                        // Look picture layers showing a Studio item (R9, tolerant, absent = none).
                        if (wj.has("visShow") && wj.get("visShow").isJsonObject()) {
                            for (java.util.Map.Entry<String, JsonElement> e
                                    : wj.getAsJsonObject("visShow").entrySet()) {
                                if (e.getValue().isJsonPrimitive()) {
                                    wo.getVisShow().put(e.getKey(), e.getValue().getAsString());
                                }
                            }
                        }
                        // Blend against what is beneath (tolerant read, absent = NORMAL).
                        if (hasValue(wj, "overlayBlendMode")) {
                            wo.setOverlayBlendMode(wj.get("overlayBlendMode").getAsString());
                        }
                        // G5 attach/detach (tolerant, absent = detached)
                        if (hasValue(wj, "attachedClipId")) {
                            wo.setAttachedClipId(wj.get("attachedClipId").getAsString());
                            if (hasValue(wj, "attachOffsetMs")) {
                                wo.setAttachOffsetMs(wj.get("attachOffsetMs").getAsLong());
                            }
                            if (hasValue(wj, "attachDurationMs")) {
                                wo.setAttachDurationMs(wj.get("attachDurationMs").getAsLong());
                            }
                            if (hasValue(wj, "stratified")) {
                                wo.setStratified(wj.get("stratified").getAsBoolean());
                            }
                        }
                        // §4.5 per-object eye/lock (tolerant: absent = false).
                        if (hasValue(wj, "objHidden")) wo.setHidden(wj.get("objHidden").getAsBoolean());
                        if (hasValue(wj, "objLocked")) wo.setLocked(wj.get("objLocked").getAsBoolean());
                        project.getTimeline().addWaveformOverlay(wo);
                      } catch (Exception ex) {
                        FLog.e(TAG, "Skipping malformed waveform overlay #" + i, ex);
                        project.addLoadSkip("Audio visualizer #" + (i + 1));
                      }
                    }
                    // Attached windows re-derive from their hosts' CURRENT spans on load.
                    project.getTimeline().resyncAttachedVisualizers();
                }

                // G9 link groups (tolerant: absent = unlinked). Members that don't resolve to a
                // live payload are dropped; a group left <2 dissolves — logged in prune, never a
                // hard failure (PLAN_G9_LINK_ENGINE.md §2).
                if (hasValue(tl, "linkGroups")) {
                    JsonArray lgArr = tl.getAsJsonArray("linkGroups");
                    for (int i = 0; i < lgArr.size(); i++) {
                        try {
                            JsonObject gj = lgArr.get(i).getAsJsonObject();
                            String gid = gj.has("id") ? gj.get("id").getAsString()
                                    : java.util.UUID.randomUUID().toString();
                            com.fadcam.ui.faditor.layers.LinkGroup g =
                                    new com.fadcam.ui.faditor.layers.LinkGroup(gid);
                            if (hasValue(gj, "properties")) {
                                for (com.google.gson.JsonElement pe : gj.getAsJsonArray("properties")) {
                                    try {
                                        g.properties.add(com.fadcam.ui.faditor.layers
                                                .LinkedProperty.valueOf(pe.getAsString()));
                                    } catch (IllegalArgumentException ignored) {
                                        // Unknown future axis — drop it, keep the group.
                                    }
                                }
                            }
                            if (hasValue(gj, "members")) {
                                for (com.google.gson.JsonElement me : gj.getAsJsonArray("members")) {
                                    JsonObject mj = me.getAsJsonObject();
                                    if (!hasValue(mj, "kind") || !mj.has("id")) continue;
                                    com.fadcam.ui.faditor.layers.LinkMember m =
                                            new com.fadcam.ui.faditor.layers.LinkMember(
                                                    mj.get("kind").getAsString(),
                                                    mj.get("id").getAsString(),
                                                    hasValue(mj, "host") && mj.get("host").getAsBoolean());
                                    if (hasValue(mj, "hostOffsetMs")) {
                                        m.hostOffsetMs = mj.get("hostOffsetMs").getAsLong();
                                    }
                                    g.members.add(m);
                                }
                            }
                            if (g.members.size() >= 2) project.getTimeline().addLinkGroup(g);
                        } catch (Exception e) {
                            android.util.Log.w("ProjectStorage",
                                    "dropping unreadable linkGroup[" + i + "]: " + e.getMessage());
                        }
                    }
                }
                // One write-point pass + rebuild the transient G5-preset view (plan §3/§4.1).
                project.getTimeline().resyncLinkGroups();
                project.getTimeline().synthesizeG5PresetLinkGroups();
            }

            // Restore sprite-sheet definitions (schema v9, project level). Tolerant:
            // absent on every pre-v9 project. sheetUri comes back project://-relative
            // and is resolved to an absolute URI here (imageUri convention).
            if (hasValue(obj, "spriteSheets")) {
                JsonArray sheetsArr = obj.getAsJsonArray("spriteSheets");
                for (int i = 0; i < sheetsArr.size(); i++) {
                    try {
                        com.fadcam.ui.faditor.sprite.SpriteSheet sheet =
                                com.fadcam.ui.faditor.sprite.SpriteSheet.fromJson(
                                        sheetsArr.get(i).getAsJsonObject());
                        if (!sheet.getSheetUri().isEmpty()) {
                            sheet.setSheetUri(fromStorageUri(projectDir,
                                    sheet.getSheetUri()).toString());
                        }
                        if (sheet.isSequence()) {
                            java.util.List<String> abs = new java.util.ArrayList<>();
                            for (String u : sheet.getFrameUris()) {
                                abs.add(u == null || u.isEmpty() ? ""
                                        : fromStorageUri(projectDir, u).toString());
                            }
                            sheet.setSequenceFrames(abs);
                        }
                        project.getSpriteSheets().add(sheet);
                    } catch (Exception e) {
                        // Said, never silent (work-loss audit 2026-11-10): a sheet dropped here without a
                        // word was gone for good at the next save, with every animation cut from it.
                        // A skip puts up the "some parts couldn't be loaded" choice and holds saves.
                        FLog.e(TAG, "Sprite sheet #" + (i + 1) + " could not be read", e);
                        project.addLoadSkip("Sprite sheet #" + (i + 1));
                    }
                }
            }

            // Restore avatar rigs (schema v10, project level). Tolerant: absent pre-v10.
            if (hasValue(obj, "avatarRigs")) {
                JsonArray rigsArr = obj.getAsJsonArray("avatarRigs");
                for (int i = 0; i < rigsArr.size(); i++) {
                    try {
                        project.getAvatarRigs().add(
                                com.fadcam.ui.faditor.avatar.AvatarRig.fromJson(
                                        rigsArr.get(i).getAsJsonObject()));
                    } catch (Exception e) {
                        // As for sprite sheets above: a puppet dropped in silence is a puppet deleted.
                        FLog.e(TAG, "Character #" + (i + 1) + " could not be read", e);
                        project.addLoadSkip("Character #" + (i + 1));
                    }
                }
            }

            // Restore placed sprite overlays (schema v9, timeline level).
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (hasValue(tl, "spriteOverlays")) {
                    JsonArray spArr = tl.getAsJsonArray("spriteOverlays");
                    for (int i = 0; i < spArr.size(); i++) {
                        try {
                            JsonObject sj = spArr.get(i).getAsJsonObject();
                            com.fadcam.ui.faditor.sprite.SpriteOverlayItem so =
                                    new com.fadcam.ui.faditor.sprite.SpriteOverlayItem(
                                            sj.get("id").getAsString(),
                                            sj.get("sheetId").getAsString());
                            if (hasValue(sj, "name")) so.setName(sj.get("name").getAsString());
                            if (hasValue(sj, "centerX") && hasValue(sj, "centerY")) {
                                so.setCenter(sj.get("centerX").getAsFloat(),
                                        sj.get("centerY").getAsFloat());
                            }
                            if (hasValue(sj, "sizeFraction")) so.setSizeFraction(sj.get("sizeFraction").getAsFloat());
                            if (hasValue(sj, "rotationDeg")) so.setRotationDeg(sj.get("rotationDeg").getAsFloat());
                            if (hasValue(sj, "opacity")) so.setOpacity(sj.get("opacity").getAsFloat());
                            // FADE_KNOBS §2.5 (tolerant, absent = 0)
                            if (hasValue(sj, "fadeInMs")) so.setFadeInMs(sj.get("fadeInMs").getAsLong());
                            if (hasValue(sj, "fadeOutMs")) so.setFadeOutMs(sj.get("fadeOutMs").getAsLong());
                            if (hasValue(sj, "flipH")) so.setFlipH(sj.get("flipH").getAsBoolean());
                            if (hasValue(sj, "cellAspect")) so.setCellAspect(sj.get("cellAspect").getAsFloat());
                            if (hasValue(sj, "flipV")) so.setFlipV(sj.get("flipV").getAsBoolean());
                            long sStart = hasValue(sj, "startMs") ? sj.get("startMs").getAsLong() : 0;
                            long sEnd = hasValue(sj, "endMs") ? sj.get("endMs").getAsLong() : Long.MAX_VALUE;
                            so.placeTimeRange(sStart, sEnd);
                            if (sj.has("spaceLink") && sj.get("spaceLink").isJsonObject()) {
                                so.setSpaceLink(com.fadcam.ui.faditor.model.SpaceLink.fromJson(
                                        sj.getAsJsonObject("spaceLink")));
                            }
                            // Audit 1.3. Unlike the three above, this one sits inside a
                            // `catch (Exception ignored)`, so an explicit null does not
                            // break the load — it silently drops THIS SPRITE and moves on.
                            if (hasValue(sj, "layerId") && !sj.get("layerId").isJsonNull()) {
                                so.setLayerId(sj.get("layerId").getAsString());
                            }
                            if (hasValue(sj, "endBehavior")) so.setEndBehavior(sj.get("endBehavior").getAsString());
                            so.setContinuesUntilBlocked(
                                    sj.has("continues") && sj.get("continues").getAsBoolean());
                            if (sj.has("startFrame")) {
                                so.setSequenceStartFrame(sj.get("startFrame").getAsInt());
                            }
                            if (hasValue(sj, "avatarRigId")) {
                                so.setAvatarRigId(sj.get("avatarRigId").getAsString());
                            }
                            if (hasValue(sj, "avatarTrack") && sj.get("avatarTrack").isJsonObject()) {
                                com.fadcam.ui.faditor.avatar.AvatarParamTrack t =
                                        com.fadcam.ui.faditor.avatar.AvatarParamTrack
                                                .fromJson(sj.getAsJsonObject("avatarTrack"));
                                if (!t.isEmpty()) so.setAvatarTrack(t);
                            }
                            if (hasValue(sj, "characterRef")) so.setCharacterRef(sj.get("characterRef").getAsString());
                            if (hasValue(sj, "characterUid")) so.setCharacterUid(sj.get("characterUid").getAsString());
                            if (hasValue(sj, "characterTake")) so.setCharacterTake(sj.get("characterTake").getAsString());
                            if (hasValue(sj, "characterActing")) so.setCharacterActing(sj.get("characterActing").getAsString());
                            if (hasValue(sj, "characterTakeOffsetMs")) so.setCharacterTakeOffsetMs(sj.get("characterTakeOffsetMs").getAsLong());
                            if (hasValue(sj, "frameTrack")) {
                                JsonArray ftArr = sj.getAsJsonArray("frameTrack");
                                for (int k = 0; k < ftArr.size(); k++) {
                                    JsonObject kj = ftArr.get(k).getAsJsonObject();
                                    long t = kj.get("t").getAsLong();
                                    if (hasValue(kj, "p")) {
                                        com.fadcam.ui.faditor.sprite.FrameTrack.Key pk =
                                                com.fadcam.ui.faditor.sprite.FrameTrack.Key
                                                        .ofPreset(t, kj.get("p").getAsString());
                                        if (hasValue(kj, "ph")) {
                                            pk.phaseMs = Math.max(0, kj.get("ph").getAsLong());
                                        }
                                        so.getFrameTrack().put(pk);
                                    } else if (hasValue(kj, "c")) {
                                        so.getFrameTrack().put(
                                                com.fadcam.ui.faditor.sprite.FrameTrack.Key
                                                        .ofCell(t, kj.get("c").getAsInt()));
                                    }
                                }
                            }
                            if (hasValue(sj, "keyframes")) {
                                JsonObject tracksJson = sj.getAsJsonObject("keyframes");
                                for (java.util.Map.Entry<String, JsonElement> e
                                        : tracksJson.entrySet()) {
                                    com.fadcam.ui.faditor.keyframe.KeyframeTrack tr =
                                            so.getKeyframes().getOrCreate(e.getKey());
                                    JsonArray kfArr = e.getValue().getAsJsonArray();
                                    for (int k = 0; k < kfArr.size(); k++) {
                                        JsonObject kj = kfArr.get(k).getAsJsonObject();
                                        tr.put(kj.get("t").getAsLong(), kj.get("v").getAsFloat(),
                                                com.fadcam.ui.faditor.keyframe.Easing.fromName(
                                                        kj.get("e").getAsString()));
                                    }
                                }
                            }
                            // SPEC Z slice 1 — corner pin, TOLERANT, and that is the whole
                            // contract: an absent key is zero and zero is undistorted, so every
                            // project written before a sprite could bend loads and renders
                            // exactly as it always did. Nothing here can fail on old JSON because
                            // nothing here is required.
                            for (int pc = 0; pc < 4; pc++) {
                                for (int pa = 0; pa < 2; pa++) {
                                    String pk = com.fadcam.ui.faditor.model.CornerPin
                                            .jsonKeyFor(pc, pa);
                                    if (hasValue(sj, pk)) {
                                        so.setCornerPin(pc, pa, sj.get(pk).getAsFloat());
                                    }
                                }
                            }
                            // The bend, same tolerance: a mesh that cannot be parsed costs the
                            // bend and never the sprite.
                            if (hasValue(sj, "mesh")) {
                                try {
                                    so.setMesh(com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec
                                            .fromJson(sj.getAsJsonObject("mesh")));
                                } catch (Exception ignored) { }
                            }
                            // Its own effects: a stack that cannot be read costs the effects, never the sprite.
                            if (hasValue(sj, "fx")) {
                                try {
                                    so.setFx(com.fadcam.ui.faditor.fx.FxStack.fromJson(sj.getAsJsonObject("fx")));
                                } catch (Exception ignored) { }
                            }
                            // §4.5 per-object eye/lock (tolerant: absent = false).
                            if (hasValue(sj, "objHidden")) so.setHidden(sj.get("objHidden").getAsBoolean());
                            if (hasValue(sj, "objLocked")) so.setLocked(sj.get("objLocked").getAsBoolean());
                            if (hasValue(sj, "rigidMotionBlur")) {
                                so.setRigidMotionBlurEnabled(sj.get("rigidMotionBlur").getAsBoolean());
                            }
                            readMotionBlurModes(sj, so);
                            so.setRigidMotionShutter(readRigidMotionShutter(sj));
                            so.setRigidMotionShutterKeys(readRigidMotionShutterKeys(sj));
                            project.getTimeline().addSpriteOverlay(so);
                        } catch (Exception ignored) { }
                    }
                }
            }

            // Restore transitions
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (hasValue(tl, "transitions")) {
                    JsonArray transArr = tl.getAsJsonArray("transitions");
                    for (int i = 0; i < transArr.size(); i++) {
                        JsonObject tj = transArr.get(i).getAsJsonObject();
                        try {
                            com.fadcam.ui.faditor.model.Transition.Type type =
                                    com.fadcam.ui.faditor.model.Transition.Type.valueOf(
                                            tj.get("type").getAsString());
                            long dur = hasValue(tj, "durationMs") ? tj.get("durationMs").getAsLong() : 500;
                            int clipIdx = hasValue(tj, "clipIndex") ? tj.get("clipIndex").getAsInt() : 0;
                            float fuzz = hasValue(tj, "fuzziness") ? tj.get("fuzziness").getAsFloat() : 0f;
                            com.fadcam.ui.faditor.model.Transition transition =
                                    new com.fadcam.ui.faditor.model.Transition(type, dur, clipIdx, fuzz);
                            // STU-1m: a Push / Wipe saved before Slide existed keeps its squeeze
                            transition.squeeze = !hasValue(tj, "squeeze") || tj.get("squeeze").getAsBoolean();
                            if (type == com.fadcam.ui.faditor.model.Transition.Type.GL_SHADER) {
                                transition.glTransitionId = hasValue(tj, "glTransitionId")
                                        ? tj.get("glTransitionId").getAsString() : "CrossZoom";
                                if (hasValue(tj, "paramOverrides")) {
                                    JsonObject params = tj.getAsJsonObject("paramOverrides");
                                    java.util.Map<String, Float> overrides = new java.util.HashMap<>();
                                    for (java.util.Map.Entry<String, JsonElement> e : params.entrySet()) {
                                        overrides.put(e.getKey(), e.getValue().getAsFloat());
                                    }
                                    transition.paramOverrides = overrides;
                                }
                            }
                            project.getTimeline().addTransition(transition);
                        } catch (Exception ignored) { }
                    }
                }
            }

            // Restore schema-v8 layer block (PLAN Part 2 + §4.2, extended M6). Additive,
            // .has()-guarded. The Track model itself is a synchronized view rebuilt from
            // the flat lists on access (see Timeline) — the masterTrack/layers/audioTracks
            // arrays are otherwise the dual-write mirror of the flat lists (payloads
            // referenced by id) and need no separate reconstruction. BUT per-track flags
            // (collapsed/hidden/locked/muted/zIndex) have no home on the flat lists, so M6
            // restores them here into Timeline's persistent trackFlags side-table
            // (Timeline.getOrCreateTrackFlags) keyed by each track's serialized id — the
            // same "master"/"text"/"audio" ids the view builders assign.
            if (hasValue(obj, "timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (hasValue(tl, "rippleMode")) {
                    project.getTimeline().setRippleMode(tl.get("rippleMode").getAsString());
                }
                if (hasValue(tl, "talk")) {
                    JsonArray t = tl.getAsJsonArray("talk");
                    java.util.List<long[]> talk = new java.util.ArrayList<>();
                    for (int i = 0; i + 1 < t.size(); i += 2) talk.add(new long[]{t.get(i).getAsLong(), t.get(i + 1).getAsLong()});
                    project.getTimeline().setTalk(talk, hasValue(tl, "talkOf") ? tl.get("talkOf").getAsString() : "");
                }
                // Absent = the older clock (clips end to end), whatever a new project would start on.
                project.getTimeline().setClipsOverlapAtTransitions(hasValue(tl, "clipsOverlapAtTransitions")
                        && tl.get("clipsOverlapAtTransitions").getAsBoolean());
                project.getTimeline().setCaptionsEndAtCut(hasValue(tl, "captionsEndAtCut")
                        && tl.get("captionsEndAtCut").getAsBoolean());
                if (hasValue(tl, "layers")) {
                    JsonObject layersBlock = tl.getAsJsonObject("layers");
                    // M10: restore user-created track DEFINITIONS first — Timeline.getLayers()/
                    // getAudioTracks() need these present so a still-EMPTY user-created track
                    // (no items yet) still shows up as a track after reload, not just tracks
                    // that happen to have items on the flat lists.
                    if (hasValue(layersBlock, "trackDefs")) {
                        for (JsonElement e : layersBlock.getAsJsonArray("trackDefs")) {
                            JsonObject dj = e.getAsJsonObject();
                            if (!dj.has("id") || !hasValue(dj, "kind")) continue;
                            com.fadcam.ui.faditor.layers.TrackKind kind =
                                    com.fadcam.ui.faditor.layers.TrackKind.fromName(dj.get("kind").getAsString());
                            String defName = hasValue(dj, "name") ? dj.get("name").getAsString() : "Layer";
                            project.getTimeline().restoreLayerTrackDef(
                                    new com.fadcam.ui.faditor.layers.LayerTrackDef(
                                            dj.get("id").getAsString(), kind, defName));
                        }
                    }
                    if (hasValue(layersBlock, "masterTrack")) {
                        restoreTrackFlags(project.getTimeline(),
                                layersBlock.getAsJsonObject("masterTrack"));
                    }
                    if (hasValue(layersBlock, "layers")) {
                        for (JsonElement e : layersBlock.getAsJsonArray("layers")) {
                            restoreTrackFlags(project.getTimeline(), e.getAsJsonObject());
                        }
                    }
                    if (hasValue(layersBlock, "audioTracks")) {
                        for (JsonElement e : layersBlock.getAsJsonArray("audioTracks")) {
                            restoreTrackFlags(project.getTimeline(), e.getAsJsonObject());
                        }
                    }
                    if (hasValue(layersBlock, "visualizerTracks")) {   // 12-13: visualizer z order
                        for (JsonElement e : layersBlock.getAsJsonArray("visualizerTracks")) {
                            restoreTrackFlags(project.getTimeline(), e.getAsJsonObject());
                        }
                    }
                    // PHASE-P P1: restore default-track renames into the flags side-table.
                    if (hasValue(layersBlock, "trackNames")) {
                        JsonObject namesObj = layersBlock.getAsJsonObject("trackNames");
                        for (java.util.Map.Entry<String, JsonElement> e : namesObj.entrySet()) {
                            String nm = e.getValue().getAsString();
                            if (nm != null && !nm.isEmpty()) {
                                project.getTimeline()
                                        .getOrCreateTrackFlags(e.getKey()).customName = nm;
                            }
                        }
                    }
                }
                // Stage 1 P0 fix follow-up: drop any restored trackFlags entry whose id
                // provably matches no current track (see Timeline#pruneOrphanedTrackFlags's
                // doc — conservative, only removes ids that cannot possibly resolve).
                // Run once here, after every flat list AND the flags themselves are fully
                // populated, so the check has everything it needs. Logged, not silent.
                List<String> droppedFlagIds = project.getTimeline().pruneOrphanedTrackFlags();
                if (!droppedFlagIds.isEmpty()) {
                    FLog.w(TAG, "Dropped " + droppedFlagIds.size()
                            + " orphaned trackFlags entry/entries on load (no matching track): "
                            + droppedFlagIds);
                }
            }
            // Stage 1 P0 fix: capture the concurrent-instance merge guard's baseline
            // now that trackFlags is in its final post-migration/post-prune state.
            // Applies uniformly everywhere this deserializer runs (a plain load, a
            // backup recovery, or an undo/redo snapshot restore) — each produces a
            // brand-new Timeline, and whichever JSON populated THIS ONE is correctly
            // "the state further edits get compared against" for that Timeline's
            // lifetime, matching ProjectStorage#mergeTrackFlagsIfStale's needs.
            project.getTimeline().snapshotBaselineTrackFlags();

            // Restore canvas preset
            if (hasValue(obj, "canvasPreset")) {
                project.setCanvasPreset(obj.get("canvasPreset").getAsString());
            }

            // Restore pinned asset directory (schema v3+, safe defaults for older)
            if (hasValue(obj, "pinnedAssetDir")) {
                project.setPinnedAssetDir(obj.get("pinnedAssetDir").getAsString());
            }
            if (hasValue(obj, "assetDirHistory")) {
                for (JsonElement e : obj.getAsJsonArray("assetDirHistory")) {
                    String s = e.getAsString();
                    if (!project.getAssetDirHistory().contains(s)) {
                        project.getAssetDirHistory().add(s);
                    }
                }
            }

            // Restore export settings
            if (hasValue(obj, "exportSettings")) {
                JsonObject expObj = obj.getAsJsonObject("exportSettings");
                ExportSettings settings = project.getExportSettings();
                if (hasValue(expObj, "surround51")) {   // W1-P019 5.1 surround export
                    settings.setSurround51(expObj.get("surround51").getAsBoolean());
                }
                if (hasValue(expObj, "resolution")) {
                    try {
                        settings.setResolution(
                                ExportSettings.Resolution.valueOf(
                                        expObj.get("resolution").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (hasValue(expObj, "quality")) {
                    try {
                        settings.setQuality(
                                ExportSettings.Quality.valueOf(
                                        expObj.get("quality").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (hasValue(expObj, "format")) {
                    try {
                        settings.setFormat(
                                ExportSettings.Format.valueOf(
                                        expObj.get("format").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (hasValue(expObj, "cleanAudio")) {
                    settings.setCleanAudio(expObj.get("cleanAudio").getAsBoolean());
                }
            }

            // STU-7 step 3: the blur each object takes from an effect layer above it.
            com.fadcam.ui.faditor.motion.MotionLayers.resolve(project.getTimeline());

            project.getTimeline().filmKeysAreInPlace();   // every clip and transition is read: as saved is right
            // STU-5 choice A: an older project moves onto the clock where clips overlap at a transition, its layers
            // keeping their place over the footage (once: the flag is saved). Undo snapshots come through here too.
            // Only a project saved before the choice (no clipsOverlapAtTransitions at all): one switched back to the
            // older clock in Settings says false and stays there.
            if (com.fadcam.ui.faditor.model.OverlapMigration.ENABLED
                    && !(obj.has("timeline") && obj.get("timeline").isJsonObject()
                        && hasValue(obj.getAsJsonObject("timeline"), "clipsOverlapAtTransitions"))) {
                com.fadcam.ui.faditor.model.OverlapMigration.on(project.getTimeline());
            }

            project.restoreLastModified(savedStamp);
            return project;
        }
    }

    // ── Project summary (lightweight) ────────────────────────────────

    /**
     * Lightweight summary of a saved project for list display.
     * Avoids loading full project data.
     */
    public static class ProjectSummary {

        @NonNull
        public final String id;

        @NonNull
        public final String name;

        public final long createdAt;

        public final long lastModified;

        /** First clip's video URI string (can be null). */
        @Nullable
        public final String videoUri;

        /**
         * The picture that stands for the project on the lobby and in the Library (can be null): the first clip
         * that is not the generated black spacer, else the first picture layer ({@link ProjectCover}).
         */
        @Nullable
        public final String coverUri;

        public ProjectSummary(@NonNull String id, @NonNull String name,
                              long createdAt, long lastModified,
                              @Nullable String videoUri) {
            this(id, name, createdAt, lastModified, videoUri, videoUri);
        }

        public ProjectSummary(@NonNull String id, @NonNull String name,
                              long createdAt, long lastModified,
                              @Nullable String videoUri, @Nullable String coverUri) {
            this.id = id;
            this.name = name;
            this.createdAt = createdAt;
            this.lastModified = lastModified;
            this.videoUri = videoUri;
            this.coverUri = coverUri;
        }
    }
}
