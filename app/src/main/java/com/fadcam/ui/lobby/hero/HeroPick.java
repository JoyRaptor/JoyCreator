package com.fadcam.ui.lobby.hero;

/**
 * What the lobby hero plays (HERO-1). Pure Java, so the fallback order is tested on a plain JVM.
 *
 * <p>The owner keeps the old behaviour selectable: {@link Mode#SHARP} (the default) plays the room's clip when it
 * left one, else its older moving sheet, else a slow drift over the still; {@link Mode#CLASSIC} is the lobby as it was
 * before 12-05 (sheet, else drift); {@link Mode#STILL} never moves. With the phone's "remove animations" on, nothing
 * moves whatever the mode.</p>
 */
public final class HeroPick {

    /** The person's choice (Settings, "Lobby pictures"). */
    public enum Mode { SHARP, CLASSIC, STILL }

    /** What to show. */
    public enum Shown { CLIP, SHEET, DRIFT, STILL }

    private HeroPick() {}

    /**
     * @param hasClip  a hero clip ({@code .hero.mp4}) is beside the still
     * @param hasSheet an older moving sheet ({@code .CxR.sprite.webp}) is beside the still
     * @param animationsOff the phone asked for no animations
     */
    public static Shown choose(Mode mode, boolean hasClip, boolean hasSheet, boolean animationsOff) {
        if (animationsOff || mode == Mode.STILL) return Shown.STILL;
        if (mode == Mode.SHARP && hasClip) return Shown.CLIP;
        if (hasSheet) return Shown.SHEET;
        return Shown.DRIFT;
    }

    /** A stored name back to a mode; anything unknown is the default. */
    public static Mode mode(String stored) {
        if (stored != null) {
            for (Mode m : Mode.values()) if (m.name().equalsIgnoreCase(stored)) return m;
        }
        return Mode.SHARP;
    }

    /**
     * How big the clip's copy of a {@code w} x {@code h} stage is drawn: the card shows the stage's whole height ({@link HeroStageRecorder}), so the copy
     * is the card's height {@code ch} tall (never bigger than the stage). Item 43 (12-06): drawing it at the window's own size
     * (1080 x 1034 on the Note 9, for a card about 600 tall) every second frame was what tipped the room's frames late.
     * Returns {w, h, scale}.
     */
    public static float[] drawSize(int w, int h, int ch) {
        float k = Math.min(1f, ch / (float) h);
        return new float[]{Math.max(2, Math.round(w * k)), Math.max(2, Math.round(h * k)), k};
    }

    /**
     * The clip's pixel size for a hero card of {@code w} x {@code h} on screen: the card's own size, kept to the
     * card's shape, at most {@code maxW} wide, both sides even (H.264 needs it) and at least 64.
     * Returns {@code {w, h}}.
     */
    public static int[] clipSize(int w, int h, int maxW) {
        if (w <= 0 || h <= 0) { w = 1080; h = 608; }
        if (w > maxW) {
            h = Math.round(h * (maxW / (float) w));
            w = maxW;
        }
        w = Math.max(64, w & ~1);
        h = Math.max(64, h & ~1);
        return new int[]{w, h};
    }

    /**
     * The part of a {@code sw} x {@code sh} picture that fills a {@code dw} x {@code dh} card without stretching
     * (centre crop). Returns {@code {left, top, width, height}} in the picture's pixels.
     */
    public static int[] centreCrop(int sw, int sh, int dw, int dh) {
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) return new int[]{0, 0, Math.max(0, sw), Math.max(0, sh)};
        if ((long) sw * dh > (long) sh * dw) {          // wider than the card: trim the sides
            int w = Math.round(sh * (float) dw / dh);
            return new int[]{(sw - w) / 2, 0, w, sh};
        }
        int h = Math.round(sw * (float) dh / dw);        // taller: trim top and bottom
        return new int[]{0, (sh - h) / 2, sw, h};
    }

    /**
     * Where a {@code fw} x {@code fh} sprite frame sits in a {@code bw} x {@code bh} card (SpriteLab's hero): whole,
     * centred, as big as fits within 90% of the card's height (it breathes under the hero's words); a whole-number scale
     * for pixel art, so every pixel stays square. Returns {@code {left, top, width, height}}.
     */
    public static int[] fitWhole(int fw, int fh, int bw, int bh, boolean pixelArt) {
        if (fw <= 0 || fh <= 0 || bw <= 0 || bh <= 0) return new int[]{0, 0, Math.max(0, bw), Math.max(0, bh)};
        float s = Math.min(bw / (float) fw, bh * 0.9f / fh);
        if (pixelArt && s >= 1f) s = (float) Math.floor(s);
        int w = Math.max(1, Math.round(fw * s)), h = Math.max(1, Math.round(fh * s));
        return new int[]{(bw - w) / 2, (bh - h) / 2, w, h};
    }

    /** The most separate pictures a sequence hero plays (about 8 seconds at 12 fps); the rest are left out. */
    public static final int MAX_SEQUENCE_FRAMES = 96;

    /**
     * A SpriteLab frame sequence (separate pictures) played live: the frames are laid into one sheet so the sheet hero
     * plays them. How many frames, how much smaller each is decoded (a power of two) so the whole run fits in
     * {@code maxPixels} (the memory one big sheet may use) and no side passes {@code maxSide} (what every GPU can
     * draw as one picture), and the sheet's grid.
     *
     * @return {frames used, inSampleSize, cols, rows}; frames used is 0 when there is nothing to play
     */
    public static int[] sequencePlan(int frameW, int frameH, int count, long maxPixels, int maxSide) {
        if (frameW <= 0 || frameH <= 0 || count < 2) return new int[]{0, 1, 0, 0};
        int n = Math.min(count, MAX_SEQUENCE_FRAMES);
        int cols = (int) Math.ceil(Math.sqrt(n)), rows = (n + cols - 1) / cols;
        int s = 1;
        while (frameW / s > 1 && frameH / s > 1
                && ((long) (frameW / s) * (frameH / s) * n > maxPixels
                    || (long) (frameW / s) * cols > maxSide || (long) (frameH / s) * rows > maxSide)) s *= 2;
        return new int[]{n, s, cols, rows};
    }

    /**
     * The drift's progress {@code e} (0 to 1) as drawn: moved on only once the picture has travelled a quarter of a
     * pixel ({@code travelPx} is how far its farthest point goes over the whole drift). The slow drift moves about a
     * tenth of a pixel a frame, so drawing every frame redrew the card for moves no screen shows.
     */
    public static float driftStep(float e, float travelPx) {
        if (travelPx <= 0f) return e;
        int n = Math.max(1, Math.round(travelPx / 0.25f));   // quarter-pixel steps over the whole way
        return Math.round(Math.min(1f, Math.max(0f, e)) * n) / (float) n;
    }

    /** Small frames are pixel art: at most 128 pixels on the long side. */
    public static boolean looksLikePixelArt(int frameW, int frameH) {
        return frameW > 0 && frameH > 0 && Math.max(frameW, frameH) <= 128;
    }
}
