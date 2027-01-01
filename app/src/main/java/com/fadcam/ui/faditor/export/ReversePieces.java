package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * STU-8ad: a reversed copy made in pieces, so memory stays small whatever the clip's length and size.
 *
 * <p>ffmpeg's {@code reverse} filter holds every frame it reverses in memory. One pass over a whole trimmed clip held
 * all of them: a 28 s 1080p60 clip is about 5 GB, and the Note 9 killed Google's services and then the editor (queue
 * 1081); even a 960x540 clip took the app to 1.6 GB (queue 1125). Here the clip's frames are read off the file first
 * (their own times, no decoding), split into pieces of at most {@link #framesPerPiece} frames, each piece reversed on
 * its own, and the pieces joined last-first with a stream copy. Each piece is cut by the frames' exact times, not by
 * a seek: a seek cut keeps a frame still on screen at the cut and lands a frame either way on rounding, so pieces
 * would gain or lose a frame at every join.</p>
 *
 * <p>The frames chosen are exactly the clip's frames whose own time is inside the trim ({@code [in, out)} in the
 * file's time, as ffmpeg's {@code -ss}/{@code -to} read it), each shown for as long as it was shown going forward.
 * Proven on the PC against a one-pass reverse with a lossless codec, frame for frame (steady 60 fps, 30 fps starting
 * late, uneven frame times): {@code tools/jvm-harness/run-reversebake.py}.</p>
 */
public final class ReversePieces {

    private ReversePieces() { }

    /** The decoded frames one piece may hold. */
    public static final long PIECE_BUDGET_BYTES = 256L << 20;

    /**
     * How many frames one piece holds: {@link #PIECE_BUDGET_BYTES} over a frame's size, counted at 3 bytes a pixel
     * (8-bit pictures need 1.5, 10-bit ones 3). 1080p: 43 frames; 4K: 10; never fewer than 8 or more than 600.
     */
    public static int framesPerPiece(int width, int height) {
        long frame = Math.max(1L, (long) Math.max(1, width) * Math.max(1, height) * 3L);
        return (int) Math.max(8L, Math.min(600L, PIECE_BUDGET_BYTES / frame));
    }

    /** One piece: its first and last frame's own time, and the time of the frame after it (where the next begins). */
    public static final class Piece {
        public final double first, last, next;
        public final int frames;

        Piece(double first, double last, double next, int frames) {
            this.first = first;
            this.last = last;
            this.next = next;
            this.frames = frames;
        }

        /** How long the piece shows, reversed or not: from its first frame to the frame after its last. */
        public double length() {
            return next - first;
        }
    }

    /** What ffprobe tells about the clip: its start time, picture size and every video frame's own time. */
    public static final class Probe {
        public final double startTime;
        public final int width, height;
        public final double[] times;

        Probe(double startTime, int width, int height, double[] times) {
            this.startTime = startTime;
            this.width = width;
            this.height = height;
            this.times = times;
        }
    }

    /** ffprobe's arguments for {@link #parseProbe}. */
    @NonNull
    public static String[] probeArgs(@NonNull String input) {
        return new String[] {"-v", "error", "-select_streams", "v:0",
                "-show_entries", "format=start_time:stream=width,height:packet=pts_time",
                "-of", "default=nw=1", input};
    }

    /** Reads {@link #probeArgs}'s output; null when it holds no frame times. */
    @Nullable
    public static Probe parseProbe(@Nullable String out) {
        if (out == null) return null;
        double start = 0;
        int w = 0, h = 0;
        double[] t = new double[256];
        int n = 0;
        for (String raw : out.split("\\r?\\n")) {
            String line = raw.trim();
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq), val = line.substring(eq + 1);
            try {
                switch (key) {
                    case "pts_time":
                        if (n == t.length) t = Arrays.copyOf(t, n * 2);
                        t[n++] = Double.parseDouble(val);
                        break;
                    case "start_time": start = Double.parseDouble(val); break;
                    case "width": w = Integer.parseInt(val); break;
                    case "height": h = Integer.parseInt(val); break;
                    default: break;
                }
            } catch (NumberFormatException ignored) {
                // "N/A": a packet with no time, or no start time
            }
        }
        if (n == 0) return null;
        double[] times = Arrays.copyOf(t, n);
        Arrays.sort(times);   // packets come in decoding order; frames show in time order
        return new Probe(start, w, h, times);
    }

    private static final double EPS = 1e-6;

    /**
     * The pieces for the trim {@code [inSec, outSec)} (clip time, from the file's start), first piece first: as few
     * as hold at most {@code perPiece} frames each, split evenly. Empty when no frame is inside the trim.
     */
    @NonNull
    public static List<Piece> plan(@NonNull Probe probe, double inSec, double outSec, int perPiece) {
        double a = probe.startTime + inSec - EPS, b = probe.startTime + outSec - EPS;
        double[] t = probe.times;
        int lo = 0;
        while (lo < t.length && t[lo] < a) lo++;
        int hi = lo;
        while (hi < t.length && t[hi] < b) hi++;   // frames lo .. hi-1 are inside
        int total = hi - lo, per = Math.max(1, perPiece);
        int count = (total + per - 1) / per;   // as few pieces as the limit allows, their sizes even
        List<int[]> groups = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            groups.add(new int[] {lo + (int) ((long) k * total / count), lo + (int) ((long) (k + 1) * total / count) - 1});
        }
        List<Piece> pieces = new ArrayList<>();
        for (int[] g : groups) {
            double next;
            if (g[1] + 1 < t.length) next = t[g[1] + 1];
            else if (g[1] > 0) next = t[g[1]] + (t[g[1]] - t[g[1] - 1]);
            else next = t[g[1]] + 1.0 / 30.0;
            pieces.add(new Piece(t[g[0]], t[g[1]], next, g[1] - g[0] + 1));
        }
        return pieces;
    }

    /** The most frames any piece holds (what one ffmpeg run keeps in memory at once). */
    public static int largest(@NonNull List<Piece> pieces) {
        int m = 0;
        for (Piece p : pieces) m = Math.max(m, p.frames);
        return m;
    }

    private static String sec(double s) {
        return String.format(Locale.US, "%.6f", s);
    }

    /**
     * ffmpeg's arguments to reverse one piece: seek a little before it (fast), keep the file's own times
     * ({@code -copyts}) and pick its frames by those times, reverse them, start them at 0. {@code codec} is the
     * encoder's arguments; frames keep their own times ({@code -fps_mode passthrough}: {@code reverse} and
     * {@code setpts} leave no frame rate, and a fixed-rate output would drop or repeat frames).
     */
    @NonNull
    public static String[] pieceArgs(@NonNull String input, double startTime, @NonNull Piece p,
                                     @NonNull String[] codec, @NonNull String out) {
        double from = p.first - 1e-4, to = p.last + 1e-4;
        double seek = Math.max(0.0, from - startTime - 0.5);
        List<String> a = new ArrayList<>(Arrays.asList("-copyts", "-ss", sec(seek),
                "-t", sec(to - startTime - seek + 0.5), "-i", input, "-an",
                "-vf", "select='between(t," + sec(from) + "," + sec(to) + ")',reverse,setpts=PTS-STARTPTS"));
        a.addAll(Arrays.asList(codec));
        a.addAll(Arrays.asList("-fps_mode", "passthrough", "-y", out));
        return a.toArray(new String[0]);
    }

    /**
     * The join list: the pieces last-first (the clip played backward), each with its forward length, so each one
     * starts where the frame after it used to (a piece's file ends on its last frame's start, one frame short).
     */
    @NonNull
    public static String joinList(@NonNull List<Piece> pieces, @NonNull List<String> files) {
        StringBuilder sb = new StringBuilder();
        for (int k = pieces.size() - 1; k >= 0; k--) {
            sb.append("file '").append(files.get(k).replace("'", "'\\''")).append("'\n");
            sb.append("duration ").append(sec(pieces.get(k).length())).append('\n');
        }
        return sb.toString();
    }

    /** ffmpeg's arguments to join the reversed pieces with a stream copy. */
    @NonNull
    public static String[] joinArgs(@NonNull String listFile, @NonNull String out) {
        return new String[] {"-f", "concat", "-safe", "0", "-i", listFile, "-c", "copy", "-y", out};
    }

    /**
     * ffmpeg's arguments for the finished copy: the joined picture as it is, the trim's sound reversed in one go (a
     * 30 s trim's sound is about 11 MB decoded), {@code +faststart} so the preview can seek in it.
     *
     * @param startTime when the film's first frame or sound comes, s ({@link Probe#startTime}); FFmpeg counts {@code -ss} from it
     * @param holes     where the film's sound has holes; null when it has none
     */
    @NonNull
    public static String[] finishArgs(@NonNull String video, @NonNull String input, double startTime, double inSec, double outSec,
                                      @Nullable SoundHoles holes, boolean hevc, @NonNull String out) {
        String from = String.format(Locale.US, "%.3f", inSec), first = "";
        if (holes != null) {      // the silence goes in before it is turned round, and the piece is as long as its picture to its end
            long in = Math.round((startTime + inSec) * 1000), end = Math.round((startTime + outSec) * 1000);
            SoundHoles.Read read = holes.read(in, end, 2000);
            from = String.format(Locale.US, "%.6f", Math.max(0, read.fromS - startTime));
            first = String.format(Locale.US, "%s,atrim=start=%.6f:end=%.6f,asetpts=PTS-STARTPTS,apad=whole_dur=%.3f,", read.filters,
                    in / 1000.0 - read.fromS, end / 1000.0 - read.fromS, (end - in) / 1000.0);
        }
        List<String> a = new ArrayList<>(Arrays.asList("-i", video,
                "-ss", from, "-to", String.format(Locale.US, "%.3f", outSec),
                "-i", input, "-map", "0:v", "-map", "1:a?", "-af", first + "areverse,asetpts=PTS-STARTPTS", "-c:v", "copy"));
        if (hevc) a.addAll(Arrays.asList("-tag:v", "hvc1"));
        a.addAll(Arrays.asList("-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "-y", out));
        return a.toArray(new String[0]);
    }
}
