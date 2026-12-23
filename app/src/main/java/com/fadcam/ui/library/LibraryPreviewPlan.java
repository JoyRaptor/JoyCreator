package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileKind;

import java.util.ArrayList;
import java.util.List;

/**
 * What a Library tile should show and how it is cached. Pure Java (no Android) so the rules are tested on a plain JVM.
 *
 * <p>No-clutter rule: a preview is never a loose file in the user's folder. Anything that must be kept goes in the
 * app's cache directory under a key made from the source's path, modified time and size, so a changed source gets a
 * new key and the stale one is evicted by {@link #evict}.</p>
 */
public final class LibraryPreviewPlan {

    private LibraryPreviewPlan() {}

    /** How a tile is drawn. */
    public enum Style {
        /** The kind's glyph only (nothing better is cheap yet). */
        GLYPH,
        /** A still thumbnail of the picture or a video's frame. */
        STILL,
        /** A sprite sheet played frame by frame. */
        SHEET_LOOP,
        /** A sprite clip (a run of separate pictures) played frame by frame. */
        CLIP_LOOP,
        /** The font's own name plus a sample line. */
        FONT_SPECIMEN,
        /** An audio file's loudness drawn as bars, gently moving. */
        WAVEFORM,
        /** A palette: its colours as bands. */
        SWATCHES,
        /** A paper: its colour with a little grain. */
        PAPER,
        /** A brush: a sample stroke at its thickness. */
        BRUSH_STROKE,
        /** A MusicScape look with no preview sheet beside it: a still the look draws of itself. */
        LOOK_STILL
    }

    public static Style styleOf(LibraryItem it) {
        if (it.fileKind == FileKind.FONT && it.fontPath != null) return Style.FONT_SPECIMEN;
        if (it.fileKind == FileKind.AUDIO && it.uri != null) return Style.WAVEFORM;
        if (it.uri != null && it.fileKind == FileKind.PALETTE) return Style.SWATCHES;
        if (it.uri != null && it.fileKind == FileKind.PAPER) return Style.PAPER;
        if (it.uri != null && it.fileKind == FileKind.BRUSH) return Style.BRUSH_STROKE;
        if (it.clipFrames != null && it.clipFrames.size() > 1) return Style.CLIP_LOOP;
        if (it.thumb != null && !it.thumb.isEmpty()) {
            return it.thumbSheet != null && com.fadcam.joyfolder.SheetName.parse(it.thumbSheet) != null
                    ? Style.SHEET_LOOP : Style.STILL;
        }
        if (it.uri != null && it.folderPath != null
                && it.folderPath.toLowerCase(java.util.Locale.ROOT).endsWith(".vis.json")) return Style.LOOK_STILL;
        return Style.GLYPH;
    }

    /** Cache key: changes whenever the source, its time or its size changes, or the tile size does. */
    public static String cacheKey(String source, long modified, long size, int px) {
        long h = 0xcbf29ce484222325L;
        String s = source + "|" + modified + "|" + size;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return Long.toHexString(h) + "_" + modified + "_" + px;
    }

    /** The source part of a key (everything before the first underscore), to find a source's older copies. */
    public static String sourcePart(String key) {
        int i = key.indexOf('_');
        return i < 0 ? key : key.substring(0, i);
    }

    /**
     * Milliseconds between frames. Reduced motion or battery saver slows the loop to a third but never stops it
     * (a tile is never blank or frozen on nothing).
     */
    public static long frameDelayMs(int fps, boolean reducedMotion, boolean batterySaver) {
        long d = 1000L / Math.max(1, fps);
        return reducedMotion || batterySaver ? d * 3 : d;
    }

    /** One cached file, as the evictor sees it. */
    public static final class Entry {
        public final String name;
        public final long bytes, lastUsed;

        public Entry(String name, long bytes, long lastUsed) {
            this.name = name;
            this.bytes = bytes;
            this.lastUsed = lastUsed;
        }
    }

    /** Names to delete: anything older than {@code maxAgeMs}, then the least recently used until under {@code maxBytes}. */
    public static List<String> evict(List<Entry> all, long maxBytes, long maxAgeMs, long now) {
        List<Entry> keep = new ArrayList<>(all);
        List<String> gone = new ArrayList<>();
        long total = 0;
        for (int i = keep.size() - 1; i >= 0; i--) {
            Entry e = keep.get(i);
            if (now - e.lastUsed > maxAgeMs) { gone.add(e.name); keep.remove(i); }
            else total += e.bytes;
        }
        keep.sort((a, b) -> Long.compare(a.lastUsed, b.lastUsed));
        for (Entry e : keep) {
            if (total <= maxBytes) break;
            gone.add(e.name);
            total -= e.bytes;
        }
        return gone;
    }

    /** Reduces a 0-255 loudness array to {@code bars} values in 0..1 (the loudest bar in each slice), normalised to the peak. */
    public static float[] bars(int[] wave, int bars) {
        float[] out = new float[Math.max(1, bars)];
        if (wave == null || wave.length == 0) return out;
        int peak = 1;
        for (int v : wave) peak = Math.max(peak, v);
        for (int b = 0; b < out.length; b++) {
            int from = (int) ((long) b * wave.length / out.length);
            int to = Math.max(from + 1, (int) ((long) (b + 1) * wave.length / out.length));
            int m = 0;
            for (int i = from; i < Math.min(to, wave.length); i++) m = Math.max(m, wave[i]);
            out[b] = m / (float) peak;
        }
        return out;
    }

    /** Most frames a tile keeps in memory: a long clip is thinned, evenly, so a card stays cheap. */
    public static final int MAX_TILE_FRAMES = 8;

    /** Which of {@code n} frames a tile plays: all when few, otherwise {@code max} spread from first to last. */
    public static List<Integer> pickFrames(int n, int max) {
        List<Integer> out = new ArrayList<>();
        if (n <= 0 || max <= 0) return out;
        if (n <= max) {
            for (int i = 0; i < n; i++) out.add(i);
            return out;
        }
        if (max == 1) { out.add(0); return out; }
        for (int i = 0; i < max; i++) out.add((int) Math.round(i * (n - 1) / (double) (max - 1)));
        return out;
    }

    /** A clip tile's speed: the clip's own fps, 8 when unset, never above 12 (a tile is a hint, not a player). */
    public static int clipFps(float fps) {
        if (!(fps > 0f)) return 8;
        return Math.min(12, Math.max(1, Math.round(fps)));
    }
}
