package com.fadcam.ui.player.edit;

/**
 * Sizes and rates for the player toolkit's recipes (PTK-1): the crop for a shape, the zoom that hides a
 * straightened picture's corners, a bitrate that keeps the look, and the plan that fits a video under a size. Pure.
 */
public final class FrameMath {

    private FrameMath() {}

    /** Even, at least 2 (H.264 needs even sizes). */
    /** {@link #even} for callers outside the package (tests). */
    public static int evenOf(double v) { return even(v); }

    static int even(double v) {
        int n = (int) Math.floor(v / 2.0) * 2;
        return Math.max(2, n);
    }

    /** Even and never below 0 (where a crop starts). */
    static int offset(double v) {
        return Math.max(0, (int) Math.floor(v / 2.0) * 2);
    }

    /** {w, h, x, y}: the largest centred rectangle of shape {@code aw:ah} inside a {@code w}×{@code h} picture. */
    public static int[] crop(int w, int h, int aw, int ah) {
        double want = aw / (double) ah;
        int cw, ch;
        if (w / (double) h > want) {          // too wide: trim the sides
            ch = even(h);
            cw = even(ch * want);
        } else {                              // too tall: trim top and bottom
            cw = even(w);
            ch = even(cw / want);
        }
        cw = Math.min(cw, even(w));
        ch = Math.min(ch, even(h));
        return new int[]{cw, ch, offset((w - cw) / 2.0), offset((h - ch) / 2.0)};
    }

    /** True when the picture already has this shape (within 1%), so a crop would change nothing. */
    public static boolean hasShape(int w, int h, int aw, int ah) {
        return Math.abs(w / (double) h - aw / (double) ah) < 0.01 * (aw / (double) ah);
    }

    /**
     * How much a picture turned by {@code degrees} must grow so its turned edges cover the whole frame again (the
     * corners never show): {@code cos a + sin a × longSide / shortSide}.
     */
    public static double straightenZoom(int w, int h, double degrees) {
        double a = Math.toRadians(Math.abs(degrees));
        double ratio = Math.max(w, h) / (double) Math.max(1, Math.min(w, h));
        return Math.cos(a) + Math.sin(a) * ratio;
    }

    /**
     * Bits per second for a picture of {@code outW}×{@code outH}: the source's own rate scaled by the area kept, or
     * about 0.12 bits a pixel a frame when the source does not say; between 0.8 and 25 Mbit/s.
     */
    public static long bitrate(MediaFacts f, int outW, int outH) {
        double area = (double) outW * outH;
        double b;
        if (f.videoBitrate > 0 && f.width > 0 && f.height > 0) b = f.videoBitrate * area / ((double) f.width * f.height);
        else b = area * f.fps * 0.12;
        return Math.max(800_000L, Math.min(25_000_000L, Math.round(b)));
    }

    /** How a video is fitted under a size: its picture's bitrate and its long side (0 = keep the size). */
    public static final class Shrink {
        public final long videoBitrate, audioBitrate;
        public final int longSide;
        /** Why it cannot fit (too long for the size), else null. */
        public final String refusal;

        Shrink(long v, long a, int longSide, String refusal) {
            this.videoBitrate = v;
            this.audioBitrate = a;
            this.longSide = longSide;
            this.refusal = refusal;
        }
    }

    /** Mux and encoder overshoot: aim at 92% of the size asked for. */
    static final double SHRINK_MARGIN = 0.92;

    public static Shrink shrink(MediaFacts f, double megabytes) {
        double secs = Math.max(0.5, f.seconds());
        double bits = megabytes * 1_000_000.0 * 8.0 * SHRINK_MARGIN;
        long audio = f.hasAudio ? (f.hasVideo ? 96_000L : Math.max(32_000L, Math.min(192_000L, Math.round(bits / secs)))) : 0L;
        if (!f.hasVideo) {
            return new Shrink(0, audio, 0, audio * secs > bits * 1.01 ? "too long" : null);
        }
        long video = Math.round(bits / secs) - audio;
        if (video < 150_000L) return new Shrink(0, audio, 0, "too long");
        int longSide;
        if (video >= 4_000_000L) longSide = 1920;
        else if (video >= 2_000_000L) longSide = 1280;
        else if (video >= 900_000L) longSide = 960;
        else if (video >= 450_000L) longSide = 640;
        else longSide = 480;
        int srcLong = Math.max(f.width, f.height);
        if (srcLong > 0 && longSide >= srcLong) longSide = 0;          // never made bigger
        long keep = bitrateCap(f);
        return new Shrink(Math.min(video, keep), audio, longSide, null);
    }

    /** Never more bits than the source has (a shrink never grows the file). */
    private static long bitrateCap(MediaFacts f) {
        if (f.videoBitrate > 0) return f.videoBitrate;
        if (f.sizeBytes > 0 && f.durationMs > 0) return Math.max(150_000L, f.sizeBytes * 8L * 1000L / f.durationMs);
        return Long.MAX_VALUE;
    }

    /** "scale" for a long side: the long edge becomes {@code longSide}, the other follows, both even. */
    public static String scaleLongSide(MediaFacts f, int longSide) {
        return f.width >= f.height ? "scale=" + longSide + ":-2" : "scale=-2:" + longSide;
    }

    /** Steady it trims the edge the shake moves in: 4% at the least, 12% at the most. */
    public static double steadyZoom(double amount) {
        return 1.04 + 0.08 * Math.max(0, Math.min(1, amount));
    }
}
