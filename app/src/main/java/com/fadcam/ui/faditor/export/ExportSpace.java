package com.fadcam.ui.faditor.export;

/**
 * How much room an export needs, and whether the phone clearly lacks it (code review 2026-11-11,
 * E15: nothing checked free space, so a long export ran for an hour and then failed on a full phone).
 *
 * <p>Pure arithmetic with no Android types, so it is tested on the PC. The numbers are
 * deliberately generous: this is a refusal for "clearly cannot hold it", never a precise size.</p>
 */
final class ExportSpace {

    private ExportSpace() { }

    /** From this length an export is made in 5-minute parts plus a join (ExportManager does the same). */
    static final long CHUNKED_FROM_MS = 720_000L;

    /** Room kept free beyond the estimate: the phone needs some to keep working. */
    static final long RESERVE_BYTES = 64L * 1024 * 1024;

    /** A single picture, or a clip too short to measure. */
    static final long FLOOR_BYTES = 24L * 1024 * 1024;

    private static final long AUDIO_BPS = 320_000L;

    /** Bits per second assumed for the picture at each quality; HIGH leaves the encoder on its default. */
    static long videoBitsPerSecond(String qualityName) {
        if ("LOW".equals(qualityName)) return 4_000_000L;
        if ("MEDIUM".equals(qualityName)) return 8_000_000L;
        return 20_000_000L;
    }

    /**
     * As above for a known picture size. HIGH leaves the bitrate to media3, which asks for width x height x rate x 0.14
     * (35 Mbit/s for 4K at 30, twice that at 60); 20 for every size let a 4K film start that could never fit.
     */
    static long videoBitsPerSecond(String qualityName, int w, int h, float fps) {
        if (w <= 0 || h <= 0) return videoBitsPerSecond(qualityName);
        double px = (double) w * h;
        if ("LOW".equals(qualityName)) return Math.max(500_000L, Math.round(px * 30 * 0.045));
        if ("MEDIUM".equals(qualityName)) return Math.max(500_000L, Math.round(px * 30 * 0.09));
        return Math.max(1_000_000L, Math.round(px * Math.max(30f, Math.min(120f, fps)) * 0.14));
    }

    /**
     * Bytes a film made in parts still needs: the parts not made yet, its sound, and the joined film. The parts already
     * there are on the phone, so they are not asked for again; once a minute of them exists, their own size is the
     * measure for the rest.
     */
    static long stillNeeded(long leftMs, long filmMs, long madeMs, long madeBytes, long videoBps, boolean soundMade) {
        double perMs = madeMs >= 60_000L && madeBytes > 0L ? (double) madeBytes / madeMs : videoBps / 8000.0;
        double sound = filmMs * (AUDIO_BPS / 8000.0);
        return Math.round(leftMs * perMs * 1.25 + filmMs * perMs * 1.05 + sound + (soundMade ? 0 : sound));
    }

    /** True when the phone being full is what stopped a write, by the words of any error in the chain. */
    static boolean saysFull(Throwable e) {
        for (int i = 0; e != null && i < 12; i++, e = e.getCause()) {
            String m = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
            if (e instanceof NoRoom || m.contains("enospc") || m.contains("no space left")) return true;
        }
        return false;
    }

    /** Free bytes in the smaller of the places, or -1 when none can be read. A place with none left is full, not unknown. */
    static long freeIn(java.io.File... places) {
        long free = -1L;
        for (java.io.File p : places) {
            if (p == null || p.getTotalSpace() <= 0L) continue;
            free = free < 0L ? p.getUsableSpace() : Math.min(free, p.getUsableSpace());
        }
        return free;
    }

    /** The film's file could not be written: the engine says no more than that when the phone is full. */
    static boolean writeFailed(Throwable e) {
        for (int i = 0; e != null && i < 12; i++, e = e.getCause()) {
            if (e.getClass().getName().endsWith("MuxerException") || "Muxer error".equals(e.getMessage())) return true;
        }
        return false;
    }

    private static final int HELD_BYTES = 2 * 1024 * 1024;

    private static java.io.File heldFile(java.io.File filesDir) { return new java.io.File(filesDir, "faditor/export_room_held"); }

    /** Keep a little room for the end of the export: on a full phone what happened could not be written down. */
    static void hold(java.io.File filesDir) {
        java.io.File f = heldFile(filesDir);
        if (f.length() >= HELD_BYTES) return;
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
            o.write(new byte[HELD_BYTES]);
        } catch (java.io.IOException e) {
            letGo(filesDir);
        }
    }

    static void letGo(java.io.File filesDir) {
        //noinspection ResultOfMethodCallIgnored
        heldFile(filesDir).delete();
    }

    /** An export stopped for want of room. */
    static final class NoRoom extends java.io.IOException {
        /** Bytes the rest of it needs. */
        final long neededBytes;
        /** Parts of it are made and kept. */
        final boolean kept;

        NoRoom(long neededBytes, boolean kept, Throwable cause) {
            super("no space left on the phone", cause);
            this.neededBytes = neededBytes;
            this.kept = kept;
        }

        static NoRoom in(Throwable e) {
            for (int i = 0; e != null && i < 12; i++, e = e.getCause()) if (e instanceof NoRoom) return (NoRoom) e;
            return null;
        }
    }

    /**
     * Bytes the export may need on the phone at its most: the finished file with a quarter to
     * spare, and for a long export the parts AND the joined file, so twice that.
     *
     * @param durationMs  length of what is exported
     * @param qualityName LOW, MEDIUM or HIGH (anything else counts as HIGH)
     * @param audioOnly   sound only
     * @param singleFrame one picture
     */
    static long estimateBytes(long durationMs, String qualityName, boolean audioOnly,
                              boolean singleFrame) {
        return estimateBytes(durationMs, videoBitsPerSecond(qualityName), audioOnly, singleFrame);
    }

    static long estimateBytes(long durationMs, long videoBps, boolean audioOnly, boolean singleFrame) {
        if (singleFrame) return FLOOR_BYTES;
        long ms = Math.max(0L, durationMs);
        long bps = audioOnly ? AUDIO_BPS : videoBps + AUDIO_BPS;
        long bytes = ms / 1000L * bps / 8L;
        bytes += bytes / 4L;
        if (!audioOnly && ms >= CHUNKED_FROM_MS) bytes *= 2L;
        return Math.max(FLOOR_BYTES, bytes);
    }

    /** True when {@code freeBytes} clearly cannot hold {@code neededBytes} plus the reserve. */
    static boolean shortOfSpace(long neededBytes, long freeBytes) {
        if (freeBytes < 0L) return false;   // unknown: let the export try
        return freeBytes < neededBytes + RESERVE_BYTES;
    }

    /** How much more room to ask the person to make, in bytes. */
    static long missingBytes(long neededBytes, long freeBytes) {
        return Math.max(0L, neededBytes + RESERVE_BYTES - Math.max(0L, freeBytes));
    }
}
