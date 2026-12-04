package com.fadcam.ui.faditor.export;

import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.ExportSettings;

/**
 * Which H.264 profile an export asks for (STU-G8 low-bandwidth export), as pure logic. Only the "Low" quality, the one the
 * "Low bandwidth" chip picks, asks for Baseline so the file plays on old and cheap devices; High and Medium keep the
 * encoder's own default exactly as before. The patched media3 encoder factory derives a supported level itself.
 */
public final class ExportProfilePlan {
    private ExportProfilePlan() {}

    /** True when this quality should request the H.264 Baseline profile. */
    public static boolean wantsBaseline(@Nullable ExportSettings.Quality quality) {
        return quality == ExportSettings.Quality.LOW;
    }
}
