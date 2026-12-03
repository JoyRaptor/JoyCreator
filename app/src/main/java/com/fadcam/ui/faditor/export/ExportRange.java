package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.util.TimeFormatter;

import java.util.Locale;

/**
 * The export sheet's Range choices as pure logic (job 05): whole project, playhead to end, start to playhead, a marked
 * region, or typed From/To. Resolves a choice into the editor-timeline span the existing range export already takes
 * ({@code EXTRA_RANGE_START_MS/END_MS}); no second exporter. Whole = {@code -1,-1}.
 */
public final class ExportRange {
    private ExportRange() {}

    public enum Mode { WHOLE, PLAYHEAD_TO_END, START_TO_PLAYHEAD, REGION, CUSTOM }

    public enum Error {
        NONE,
        /** A typed time that is not m:ss.mmm or seconds. */
        BAD_TIME,
        /** To is not after From. */
        NOT_AFTER,
        /** Nothing of the choice lies inside the project (playhead at an edge, region or From past the end). */
        EMPTY
    }

    public static final class Result {
        public final boolean ok;
        public final long startMs, endMs;
        @NonNull public final Error error;

        Result(long s, long e, @NonNull Error err) {
            this.ok = err == Error.NONE;
            this.startMs = s;
            this.endMs = e;
            this.error = err;
        }

        /** The exported length; the whole project's when no range. */
        public long lengthMs(long totalMs) {
            return !ok ? 0L : (startMs < 0 ? totalMs : endMs - startMs);
        }
    }

    @NonNull
    public static Result resolve(@NonNull Mode mode, long playheadMs, long totalMs,
                                 long regionInMs, long regionOutMs,
                                 @Nullable String fromText, @Nullable String toText) {
        long head = Math.max(0L, Math.min(playheadMs, totalMs));
        switch (mode) {
            case PLAYHEAD_TO_END:
                return span(head, totalMs, totalMs);
            case START_TO_PLAYHEAD:
                return span(0L, head, totalMs);
            case REGION:
                return span(regionInMs, regionOutMs, totalMs);
            case CUSTOM: {
                long from = TimeFormatter.parseTimecodeMs(fromText);
                long to = TimeFormatter.parseTimecodeMs(toText);
                if (from < 0 || to < 0) return new Result(-1, -1, Error.BAD_TIME);
                if (to <= from) return new Result(-1, -1, Error.NOT_AFTER);
                return span(from, to, totalMs);
            }
            case WHOLE:
            default:
                return new Result(-1L, -1L, Error.NONE);
        }
    }

    private static Result span(long from, long to, long totalMs) {
        long s = Math.max(0L, from), e = Math.min(to, totalMs);
        return e > s ? new Result(s, e, Error.NONE) : new Result(-1, -1, Error.EMPTY);
    }

    /** A time as the Custom fields show it: m:ss.mmm. */
    @NonNull
    public static String prefill(long ms) {
        long m = Math.max(0L, ms);
        return String.format(Locale.US, "%d:%02d.%03d", m / 60000, (m / 1000) % 60, m % 1000);
    }
}
