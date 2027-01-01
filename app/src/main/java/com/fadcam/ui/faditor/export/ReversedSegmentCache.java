package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.FFprobeSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * L2 — bakes and caches a TRULY reversed copy of a clip's trimmed source sub-range so that
 * PING_PONG loop legs can play a real reversed segment (preview AND export point at the SAME baked
 * file → preview==export by construction). Mirrors {@link cc.joycreator.film.FlatCopies}'s
 * cache/lifecycle/off-main-warm patterns.
 *
 * <h3>Key</h3>
 * A baked file is identified by {@code sourceUri + inPointMs + outPointMs} (see {@link #keyFor}).
 * Speed is NOT part of the key — it is applied at PLAY time (the reverse leg's ExoPlayer window /
 * export item plays the baked span at the clip's speed), so a speed change does not invalidate the
 * bake. A TRIM change (different in/out) yields a different key → a cache miss → a re-bake; the stale
 * file simply ages out of the cache dir (see {@link #cleanupCache}).
 *
 * <h3>Bake</h3>
 * STU-8ad (12-16): in pieces ({@link ReversePieces}). The clip's frame times are read off the file, the
 * trim's frames reversed a few dozen at a time (ffmpeg's {@code reverse} holds every frame it reverses
 * in memory: one pass over a 28 s 1080p60 clip held about 5 GB and the Note 9 killed the editor), the
 * pieces joined last-first with a stream copy, then the trim's sound reversed in one go and added.
 * Spans over {@link #MAX_REVERSE_SPAN_MS} are still not baked (callers fall back to the forward-tail
 * and show a one-time toast). Output is written {@code +faststart} so the reversed file is itself
 * seekable for preview windowing.
 *
 * <h3>Reversed-file coordinates</h3>
 * The baked file spans the source range {@code [inPointMs, outPointMs]} played BACKWARD, so its own
 * timeline runs {@code 0 .. (outPointMs - inPointMs)} where baked-file time {@code t} corresponds to
 * source time {@code outPointMs - t} (baked-time 0 = source outPoint, i.e. the LAST forward frame).
 * Callers map a forward-leg source range {@code [startMs, endMs]} into the baked file with
 * {@code revStart = outPointMs - endMs}, {@code revEnd = outPointMs - startMs} (see
 * {@code ExportManager.buildLoopExtensionItem} and {@code MasterPlaybackEngine.addLoopReps}).
 *
 * <h3>Threading</h3>
 * {@link #bakeSync} blocks (ffmpeg) and MUST be called off the main thread — the caller warms the
 * cache on a background executor (mirroring {@code ExportService}'s remux warm), then rebuilds the
 * preview playlist / starts export back on the main thread. {@link #bakeAsync} is provided for the
 * drawer-driven "user just set PING_PONG" path.
 */
public class ReversedSegmentCache {

    private static final String TAG = "ReversedSegCache";

    /** Sub-directory under the app cache dir holding baked reversed segments. */
    private static final String CACHE_DIR = "reversed";

    /**
     * Max trimmed-span length (ms) we will bake: above this, callers keep the forward-tail fallback +
     * a one-time toast. ~30s per PLAN_LOOP_PINGPONG.md L2. (It guarded memory when the whole span was
     * reversed in one pass; since STU-8ad the pieces keep memory small, and it bounds the bake's time.)
     */
    public static final long MAX_REVERSE_SPAN_MS = 30_000L;

    @NonNull
    private final Context context;

    public ReversedSegmentCache(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    // ── Key / paths ──────────────────────────────────────────────────────

    /** Stable cache key for a source URI + trimmed sub-range (speed excluded — applied at play time). */
    @NonNull
    public static String keyFor(@NonNull Uri sourceUri, long inPointMs, long outPointMs) {
        return sourceUri.toString() + "|" + inPointMs + "|" + outPointMs;
    }

    /**
     * Cache-key version tag. BUMP THIS whenever the bake command / codec changes so old artifacts
     * from a previous codec (e.g. the pre-unpark ~40Mbps L4.0-violating libx264 files) can NEVER be
     * mistaken for a current bake — a stale file would silently break preview==export parity. v2 =
     * the single-codec HEVC-first chain (hevc_mediacodec → hardened libx264 fallback). v3 = the
     * HEVC copy cropped back to the source's size (STU-5o: the Note 9 encoder padded 640x360 to
     * 640x376, and the padding showed as a strip in the export and a sideways shift in the preview).
     * v4 = made in pieces (STU-8ad), every frame of the trim kept at its own time (the one-pass HEVC
     * copies left the frame rate to the encoder's default). v5 = silence kept where the film's sound has holes
     * (STU-holesread); a v4 copy of a film without holes is the same and goes on being used ({@link #keep}).
     */
    private static final String KEY_VERSION = "v5", BEFORE_HOLES = "v4";

    /** v4 copies that go on being used, in this sitting; the ones of earlier ones have a small file beside them. */
    private static final java.util.Set<String> KEPT = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * A v4 copy is used on. It is not renamed: the preview may have it open, or an export in the other process.
     *
     * @param always false when only this sitting has to make do with it
     */
    private static void keep(@NonNull File old, boolean always) {
        KEPT.add(old.getPath());
        try {
            if (always) new File(old.getPath() + ".whole").createNewFile();
        } catch (java.io.IOException e) {
            FLog.w(TAG, "looked at again another time: " + old.getName() + ": " + e.getMessage());
        }
    }

    /**
     * The baked-file location for a key (may not exist yet). Filename embeds a hash of the full key
     * so different sources / trims never collide, plus the in/out ms for human-readable cache dirs.
     * The {@link #KEY_VERSION} tag is folded into the hash AND the filename so a codec/command change
     * invalidates every prior artifact.
     */
    @NonNull
    public File fileFor(@NonNull Uri sourceUri, long inPointMs, long outPointMs) {
        File f = fileFor(sourceUri, inPointMs, outPointMs, KEY_VERSION);
        if (f.isFile()) return f;
        File old = fileFor(sourceUri, inPointMs, outPointMs, BEFORE_HOLES);
        return old.isFile() && (KEPT.contains(old.getPath()) || new File(old.getPath() + ".whole").isFile()) ? old : f;
    }

    @NonNull
    private File fileFor(@NonNull Uri sourceUri, long inPointMs, long outPointMs, @NonNull String version) {
        File cacheDir = new File(context.getCacheDir(), CACHE_DIR);
        if (!cacheDir.exists()) cacheDir.mkdirs();
        String key = keyFor(sourceUri, inPointMs, outPointMs) + "|" + version + stampOf(sourceUri);
        String hash = String.valueOf(Math.abs(key.hashCode() % 100000));
        return new File(cacheDir, "rev-" + version + "-" + inPointMs + "-" + outPointMs
                + "-" + hash + ".mp4");
    }

    /**
     * STU-8ae (12-16): the source file's size and date, so a different file at the same path (a project deleted and
     * made again under its old name, with another film of the same name) gets its own copy instead of the old one's.
     * Empty when the source is no file this side can see (a SAF document outside shared storage): such a key is the
     * path and trim alone, as before. The path itself is already a project's own (a clip's project:// source is
     * resolved into its project folder when the project loads), so two projects never shared a copy.
     */
    @NonNull
    static String stampOf(@NonNull Uri sourceUri) {
        File f = com.fadcam.utils.SafPaths.fileOf(sourceUri);
        if (f == null || !f.isFile()) return "";
        return "|" + f.length() + "@" + f.lastModified();
    }

    /** Whether the trimmed span is short enough to bake (see {@link #MAX_REVERSE_SPAN_MS}). */
    public static boolean canBake(long inPointMs, long outPointMs) {
        long span = outPointMs - inPointMs;
        return span > 0 && span <= MAX_REVERSE_SPAN_MS;
    }

    /**
     * Whether a VALID baked reversed file already exists for this key. Validates existence + a
     * sane size (a truncated/failed bake is deleted and reported missing). Note: unlike the remux
     * cache we do NOT compare against the source file's mtime here — the key already pins the exact
     * in/out points, and the source (a recording) is immutable once imported; a re-trim changes the
     * key, not this file.
     */
    public boolean isCached(@NonNull Uri sourceUri, long inPointMs, long outPointMs) {
        File f = fileFor(sourceUri, inPointMs, outPointMs);
        if (!f.exists()) return false;
        if (f.length() < 1024) { // implausibly small → failed/partial bake
            f.delete();
            return false;
        }
        return true;
    }

    // ── Bake ──────────────────────────────────────────────────────────────

    /**
     * Synchronously bake (or reuse) the reversed segment for {@code [inPointMs, outPointMs]} of
     * {@code inputFile}. BLOCKS on ffmpeg — call OFF the main thread.
     *
     * @param sourceUri  the clip's ORIGINAL source URI (used for the cache key — must be stable
     *                   across the preview/export split, NOT the remuxed temp path)
     * @param inputFile  the actual on-disk file ffmpeg reads (may be a remuxed/faststart copy of a
     *                   raw fMP4 so fast-seek is accurate); if null, bake fails and returns null
     * @return the baked reversed file, or null if the span is un-bakeable (too long / bad range),
     *         the input is missing, or ffmpeg failed. A null return means "fall back to forward-tail".
     */
    @Nullable
    public File bakeSync(@NonNull Uri sourceUri, @Nullable File inputFile,
                         long inPointMs, long outPointMs) {
        if (!canBake(inPointMs, outPointMs)) {
            FLog.d(TAG, "Span not bakeable (span=" + (outPointMs - inPointMs)
                    + "ms > " + MAX_REVERSE_SPAN_MS + "ms guard or empty): "
                    + sourceUri.getLastPathSegment());
            return null;
        }
        File out = fileFor(sourceUri, inPointMs, outPointMs);
        if (isCached(sourceUri, inPointMs, outPointMs)) {
            FLog.d(TAG, "Reversed segment cache HIT: " + out.getName());
            return out;
        }
        if (out.exists()) out.delete();
        File old = fileFor(sourceUri, inPointMs, outPointMs, BEFORE_HOLES);
        boolean had = old.length() >= 1024;
        File input = inputFile != null && inputFile.canRead() ? inputFile : null;
        SoundHoles holes = AacIndex.holes(context, input == null ? sourceUri : Uri.fromFile(input));
        if (holes != null && holes.of(inPointMs, outPointMs).none()) holes = null;
        if (had && holes == null) {
            keep(old, true);
            return old;
        }
        File made = bake(sourceUri, inputFile, inPointMs, outPointMs, holes, fileFor(sourceUri, inPointMs, outPointMs, KEY_VERSION));
        if (made != null || !had) return made;
        keep(old, false);       // its sound runs early, and still it is better than none
        return old;
    }

    @Nullable
    private File bake(@NonNull Uri sourceUri, @Nullable File inputFile, long inPointMs, long outPointMs,
                      @Nullable SoundHoles holes, @NonNull File out) {
        FLog.i(TAG, "Baking reversed segment [" + inPointMs + "," + outPointMs + "]ms -> "
                + out.getName());
        // Baked under another name and moved into place only when whole (code review 2026-11-11).
        // It was written straight to its final name: an export or app closed part-way through left
        // a cut-off file, any file over 1 KB counts as cached, and every later preview and export
        // of that clip played the cut-off piece. The name keeps its ending so ffmpeg knows the format.
        final File finalOut = out;
        out = new File(finalOut.getParentFile(), "part-" + finalOut.getName());
        if (inputFor(sourceUri, inputFile) == null) {
            FLog.w(TAG, "Cannot bake reverse — input file missing/unreadable for "
                    + sourceUri);
            return null;
        }
        long t0 = System.currentTimeMillis();
        ReversePieces.Probe probe = probe(sourceUri, inputFile);
        List<ReversePieces.Piece> pieces = probe == null ? new ArrayList<>()
                : ReversePieces.plan(probe, inPointMs / 1000.0, outPointMs / 1000.0,
                        ReversePieces.framesPerPiece(probe.width, probe.height));
        if (pieces.isEmpty()) {
            FLog.w(TAG, "Cannot bake reverse — no frame times read inside [" + inPointMs + "," + outPointMs
                    + "]ms of " + sourceUri);
            return null;
        }
        for (int attempt = 0; attempt < CODECS.length; attempt++) {
            if (out.exists()) out.delete();
            FLog.d(TAG, "Reverse bake attempt " + (attempt + 1) + "/" + CODECS.length
                    + " (" + ATTEMPT_NAMES[attempt] + "): " + pieces.size() + " pieces of at most "
                    + ReversePieces.largest(pieces) + " frames");
            try {
                if (bakeInPieces(sourceUri, inputFile, probe, pieces, attempt, inPointMs, outPointMs, holes, out)) {
                    if (attempt < 2) cropToSource(out, inputFile, sourceUri);   // the HEVC attempts
                    if (finalOut.exists()) finalOut.delete();
                    if (!out.renameTo(finalOut)) {
                        FLog.w(TAG, "Reverse bake could not be moved into place: " + finalOut.getName());
                        out.delete();
                        return null;
                    }
                    FLog.i(TAG, "Reverse bake OK via attempt " + (attempt + 1) + " ("
                            + ATTEMPT_NAMES[attempt] + "): " + finalOut.getName() + " ("
                            + (finalOut.length() / 1024) + " KB, " + pieces.size() + " pieces of at most "
                            + ReversePieces.largest(pieces) + " frames) in "
                            + (System.currentTimeMillis() - t0) + "ms");
                    return finalOut;
                }
            } catch (Exception e) {
                FLog.w(TAG, "Reverse bake attempt " + (attempt + 1) + " ("
                        + ATTEMPT_NAMES[attempt] + ") threw: " + e.getMessage());
            }
        }
        FLog.e(TAG, "Reverse bake FAILED after " + CODECS.length + " attempts for " + out.getName());
        if (out.exists()) out.delete();
        return null;
    }

    /**
     * One attempt in pieces ({@link ReversePieces}): each piece reversed with this attempt's encoder, the pieces
     * joined last-first, the sound added. True when {@code out} is made; the pieces are removed either way.
     */
    private boolean bakeInPieces(@NonNull Uri sourceUri, @Nullable File inputFile, @NonNull ReversePieces.Probe probe,
                                 @NonNull List<ReversePieces.Piece> pieces, int attempt, long inPointMs,
                                 long outPointMs, @Nullable SoundHoles holes, @NonNull File out) throws java.io.IOException {
        File dir = new File(out.getParentFile(), "pieces-" + out.getName());
        deleteTree(dir);
        if (!dir.mkdirs()) return false;
        try {
            List<String> files = new ArrayList<>();
            for (int k = 0; k < pieces.size(); k++) {
                File piece = new File(dir, String.format(Locale.US, "p%04d.mp4", k));
                String input = inputFor(sourceUri, inputFile);
                if (input == null) return false;
                FFmpegSession s = FFmpegKit.executeWithArguments(ReversePieces.pieceArgs(
                        input, probe.startTime, pieces.get(k), CODECS[attempt], piece.getAbsolutePath()));
                if (!ReturnCode.isSuccess(s.getReturnCode()) || !piece.isFile() || piece.length() == 0) {
                    FLog.w(TAG, "Reverse bake attempt " + (attempt + 1) + " (" + ATTEMPT_NAMES[attempt]
                            + ") FAILED on piece " + (k + 1) + "/" + pieces.size() + " rc=" + s.getReturnCode()
                            + "; ffmpeg tail: " + tail(s.getOutput()));
                    return false;
                }
                files.add(piece.getAbsolutePath());
            }
            File list = new File(dir, "pieces.txt");
            java.nio.file.Files.write(list.toPath(),
                    ReversePieces.joinList(pieces, files).getBytes(StandardCharsets.UTF_8));
            File joined = new File(dir, "joined.mp4");
            FFmpegSession j = FFmpegKit.executeWithArguments(
                    ReversePieces.joinArgs(list.getAbsolutePath(), joined.getAbsolutePath()));
            if (!ReturnCode.isSuccess(j.getReturnCode()) || !joined.isFile()) {
                FLog.w(TAG, "Reverse bake: joining the pieces FAILED rc=" + j.getReturnCode()
                        + "; ffmpeg tail: " + tail(j.getOutput()));
                return false;
            }
            String input = inputFor(sourceUri, inputFile);
            if (input == null) return false;
            FFmpegSession f = FFmpegKit.executeWithArguments(ReversePieces.finishArgs(joined.getAbsolutePath(),
                    input, probe.startTime, inPointMs / 1000.0, outPointMs / 1000.0, holes, attempt < 2, out.getAbsolutePath()));
            if (!ReturnCode.isSuccess(f.getReturnCode()) || !out.isFile() || out.length() < 1024) {
                FLog.w(TAG, "Reverse bake: adding the sound FAILED rc=" + f.getReturnCode()
                        + "; ffmpeg tail: " + tail(f.getOutput()));
                return false;
            }
            return true;
        } finally {
            deleteTree(dir);
        }
    }

    private static void deleteTree(@NonNull File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        if (f.exists()) f.delete();
    }

    /** The clip's frame times, start time and picture size, read with ffprobe (no decoding); null if unreadable. */
    @Nullable
    private ReversePieces.Probe probe(@NonNull Uri sourceUri, @Nullable File inputFile) {
        String input = inputFor(sourceUri, inputFile);
        if (input == null) return null;
        FFprobeSession s = FFprobeKit.executeWithArguments(ReversePieces.probeArgs(input));
        ReversePieces.Probe p = ReturnCode.isSuccess(s.getReturnCode()) ? ReversePieces.parseProbe(s.getOutput()) : null;
        if (p == null) {
            FLog.w(TAG, "Reverse bake: the frame times could not be read rc=" + s.getReturnCode()
                    + "; ffprobe tail: " + tail(s.getOutput()));
        }
        return p;
    }

    /**
     * Asynchronously bake the reversed segment (used by the drawer's "user set PING_PONG" path so
     * the UI thread never blocks). The callback fires on ffmpeg-kit's worker thread — post back to
     * main before touching UI/player.
     */
    public void bakeAsync(@NonNull Uri sourceUri, @Nullable File inputFile,
                          long inPointMs, long outPointMs, @NonNull BakeCallback callback) {
        if (!canBake(inPointMs, outPointMs)) {
            callback.onBakeComplete(false, null, /* guardedTooLong = */
                    (outPointMs - inPointMs) > MAX_REVERSE_SPAN_MS);
            return;
        }
        new Thread(() -> {
            File out = bakeSync(sourceUri, inputFile, inPointMs, outPointMs);
            callback.onBakeComplete(out != null, out, false);
        }, "reverse-bake").start();
    }

    /**
     * The clip as ffmpeg reads it, fresh for every ffmpeg run (STU-F7, 11-28): its file when there is one on disk;
     * otherwise, for a {@code content://} clip (Downloads, the Joy Creator folder), a new SAF read parameter, because
     * FFmpegKit closes a SAF descriptor when its session ends. Such a clip was never baked before, so every ping-pong
     * leg of it played forward. Null when the clip cannot be read either way.
     */
    @Nullable
    private String inputFor(@NonNull Uri sourceUri, @Nullable File inputFile) {
        if (inputFile != null && inputFile.exists() && inputFile.canRead()) return inputFile.getAbsolutePath();
        if (!"content".equals(sourceUri.getScheme())) return null;
        try {
            return FFmpegKitConfig.getSafParameterForRead(context, sourceUri);
        } catch (Exception e) {
            FLog.w(TAG, "SAF parameter failed for " + sourceUri + ": " + e.getMessage());
            return null;
        }
    }

    /** Human-readable names for each attempt in {@link #CODECS}, for logging. */
    private static final String[] ATTEMPT_NAMES = {
            "hevc_mediacodec/nv12", "hevc_mediacodec/yuv420p", "libx264-hardened"
    };

    /**
     * The encoders, tried in order until one makes every piece. Rank-2 single-codec strategy: bake the
     * reversed leg as HEVC so the preview playlist stays hvc1 end-to-end (no mid-playlist HEVC→AVC
     * decoder swap on the shared player's surface — the leading blackout trigger), keeping ONE cache
     * file shared by preview and export.
     * <ol>
     *   <li><b>hevc_mediacodec / nv12</b> — HW HEVC encode, explicit {@code -b:v 10M}, {@code -g 30},
     *       {@code -tag:v hvc1}. NO {@code -profile}/{@code -level} flags (the suspected 0xffffffff
     *       configure trigger in the AVC sibling). nv12 is the MediaCodec-native input layout.</li>
     *   <li><b>hevc_mediacodec / yuv420p</b> — same, but {@code -pix_fmt yuv420p} in case the encoder
     *       rejects nv12 for these sources.</li>
     *   <li><b>hardened libx264</b> — the in-code fallback. Pins the stream INSIDE H.264 Level 4.0
     *       ({@code -preset veryfast -crf 23 -profile:v high -level 4.0 -maxrate 12M -bufsize 24M
     *       -pix_fmt yuv420p -g 30}) so it never renders silent-black on the Note-9-class AVC decoder;
     *       no B-frames ({@code -bf 0}), so each piece's frames are stored in the order they show and
     *       the pieces join end to end.</li>
     * </ol>
     * Every piece keeps its frames' own times ({@code -fps_mode passthrough}, see {@link ReversePieces#pieceArgs}).
     */
    private static final String[][] CODECS = {
            {"-c:v", "hevc_mediacodec", "-pix_fmt", "nv12", "-b:v", "10M", "-g", "30", "-tag:v", "hvc1"},
            {"-c:v", "hevc_mediacodec", "-pix_fmt", "yuv420p", "-b:v", "10M", "-g", "30", "-tag:v", "hvc1"},
            {"-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-profile:v", "high", "-level", "4.0",
                    "-maxrate", "12M", "-bufsize", "24M", "-pix_fmt", "yuv420p", "-g", "30", "-bf", "0"},
    };

    /** Last ~400 chars of an ffmpeg session log (for failure diagnostics without spamming). */
    @NonNull
    /**
     * STU-5o: a hardware HEVC encoder may pad the picture to its block size and not say so in the
     * stream (the Note 9 baked a 640x360 clip as 640x376), so the reversed copy played taller than
     * its clip: the export squashed the padding into a strip, the preview fitted it with bars. When
     * the copy is larger than the source (rotation applied, as ffmpeg applies it), rewrite the
     * stream's crop window with no re-encode, so every decoder shows the source's size. The crop is
     * counted from the coded picture, and an encoder may already crop part of its padding (the
     * Note 9: coded taller still, shown as 376), so the size is read again after each rewrite and
     * the crop grown by what is left (twice at most). A stream copy writes the file's header from
     * the size its input showed, one rewrite behind, and the export sizes the picture by that
     * header (it squeezed the leg to 640x360 from 376), so one plain copy at the end brings the
     * header to the cropped size. Left as it is (logged) if the sizes cannot be read, a rewrite
     * changes nothing or fails.
     */
    private void cropToSource(@NonNull File baked, @Nullable File inputFile, @NonNull Uri sourceUri) {
        int[] src = videoSize(inputFile, sourceUri);
        int[] got = videoSize(baked, null);
        if (src == null || got == null) {
            FLog.w(TAG, "Reverse bake: could not read the sizes to check for padding");
            return;
        }
        int[] first = got;
        int cropRight = 0, cropBottom = 0;
        for (int pass = 0; pass <= 2; pass++) {
            int dw = got[0] - src[0], dh = got[1] - src[1];
            if (dw == 0 && dh == 0) {
                if (pass > 0 && remux(baked, "")) {
                    FLog.i(TAG, "Reverse bake: cropped the encoder's padding (" + first[0] + "x" + first[1]
                            + " -> " + src[0] + "x" + src[1] + ", crop " + cropRight + "/" + cropBottom + ")");
                }
                return;
            }
            if (pass == 2) break;
            cropRight += dw;
            cropBottom += dh;
            if (dw < 0 || dh < 0 || cropRight > 64 || cropBottom > 64 || cropRight % 2 != 0 || cropBottom % 2 != 0) {
                FLog.w(TAG, "Reverse bake: copy is " + got[0] + "x" + got[1] + ", source " + src[0] + "x"
                        + src[1] + " — not a padding crop, left as it is");
                return;
            }
            if (!remux(baked, String.format(Locale.US, "-bsf:v hevc_metadata=crop_right=%d:crop_bottom=%d ",
                    cropRight, cropBottom))) {
                return;
            }
            int[] now = videoSize(baked, null);
            if (now == null || (now[0] == got[0] && now[1] == got[1])) {
                FLog.w(TAG, "Reverse bake: crop " + cropRight + "/" + cropBottom + " changed no size we can"
                        + " read (" + (now == null ? "none" : now[0] + "x" + now[1]) + ")");
                return;
            }
            got = now;
        }
        FLog.w(TAG, "Reverse bake: still " + got[0] + "x" + got[1] + " after two crops, source " + src[0] + "x" + src[1]);
    }

    /** Stream-copy {@code baked} onto itself with {@code extra} options (a bitstream filter, or none). */
    private boolean remux(@NonNull File baked, @NonNull String extra) {
        File next = new File(baked.getParentFile(), "crop-" + baked.getName());
        if (next.exists()) next.delete();
        String cmd = "-i \"" + baked.getAbsolutePath() + "\" -map 0 -c copy " + extra
                + "-tag:v hvc1 -movflags +faststart -y \"" + next.getAbsolutePath() + "\"";
        FFmpegSession session = FFmpegKit.execute(cmd);
        if (ReturnCode.isSuccess(session.getReturnCode()) && next.length() >= 1024
                && baked.delete() && next.renameTo(baked)) {
            return true;
        }
        FLog.w(TAG, "Reverse bake: padding crop FAILED rc=" + session.getReturnCode()
                + "; ffmpeg tail: " + tail(session.getOutput()));
        next.delete();
        return false;
    }

    /** Width and height as shown (rotation applied), or null. */
    @Nullable
    private int[] videoSize(@Nullable File file, @Nullable Uri uri) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            if (file != null && file.exists()) r.setDataSource(file.getAbsolutePath());
            else if (uri != null) r.setDataSource(context, uri);
            else return null;
            int w = Integer.parseInt(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int deg = rot == null ? 0 : Integer.parseInt(rot);
            return deg == 90 || deg == 270 ? new int[] {h, w} : new int[] {w, h};
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static String tail(@Nullable String s) {
        if (s == null) return "(none)";
        s = s.trim();
        return s.length() <= 400 ? s : s.substring(s.length() - 400);
    }

    // ── Housekeeping ──────────────────────────────────────────────────────

    /** Delete baked reversed files older than {@code maxAgeDays} to bound cache growth. */
    public void cleanupCache(int maxAgeDays) {
        File cacheDir = new File(context.getCacheDir(), CACHE_DIR);
        if (!cacheDir.exists()) return;
        long maxAgeMs = maxAgeDays * 24L * 60 * 60 * 1000;
        long now = System.currentTimeMillis();
        File[] files = cacheDir.listFiles();
        if (files == null) return;
        int deleted = 0;
        for (File f : files) {
            if (now - f.lastModified() > maxAgeMs && f.delete()) deleted++;
        }
        if (deleted > 0) FLog.i(TAG, "Cleaned up " + deleted + " cached reversed segments");
    }

    /** Callback for {@link #bakeAsync}. */
    public interface BakeCallback {
        /**
         * @param success        whether a valid baked file is now available
         * @param bakedFile      the reversed file (non-null iff success)
         * @param guardedTooLong true when the bake was SKIPPED because the span exceeds
         *                       {@link #MAX_REVERSE_SPAN_MS} (caller shows the one-time toast)
         */
        void onBakeComplete(boolean success, @Nullable File bakedFile, boolean guardedTooLong);
    }
}
