package com.fadcam.ui.faditor.export;

import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.ExportSettings;

/**
 * Which H.264 profile an export asks for (STU-G8 low-bandwidth export), as pure logic. Only the "Low" quality (the Draft chip, or Quality: Low)
 * asks for Baseline so the file plays on old and cheap devices; High and Medium keep the
 * encoder's own default exactly as before. The patched media3 encoder factory derives a supported level itself.
 */
public final class ExportProfilePlan {
    private ExportProfilePlan() {}

    /** True when this quality should request the H.264 Baseline profile. */
    public static boolean wantsBaseline(@Nullable ExportSettings.Quality quality) {
        return quality == ExportSettings.Quality.LOW;
    }

    /** The video encoder at full speed: 1080p on the Note 9 takes 22 s instead of 30 (STU-5e). */
    public static final String FULL_SPEED = "240,0";
    /** Same encoder, not at realtime priority: no operating rate asked for either. */
    public static final String SHARED = "x,1";

    /**
     * The video encoder's "operating rate,priority". At realtime priority a 4K encoder keeps the phone's whole video chip
     * for itself: the decoder of the next clip is refused and the export dies at the first cut (Note 9, 12-23, films of 4K
     * at 60; at normal priority they export, every picture on its time). So full speed is for films where nothing, neither
     * the output nor any clip, is bigger than 1080p.
     *
     * @param biggestPixels the most pixels of any picture decoded or encoded in this export; 0 = could not be read
     */
    public static String encoderPerf(long biggestPixels) {
        return biggestPixels > 0 && biggestPixels <= 1920L * 1088L ? FULL_SPEED : SHARED;
    }
}
