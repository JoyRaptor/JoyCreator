package com.fadcam.ui.faditor.compositor.lane;

import androidx.annotation.NonNull;

import com.fadcam.BuildConfig;

/**
 * Which ordered-export route one export takes (STU-7 S4).
 *
 * <ul>
 *   <li>{@code projectOrder}: the editor's request to honour each project's layer order. Ships in
 *       release: a True layer order project, or a legacy one whose look cannot change
 *       ({@link LanePlan#projectExportFallback}), exports through the lane compositor whenever
 *       {@link LaneRoute} allows the piece.</li>
 *   <li>{@code forceOrdered} and readback samples: debug instruments for the C4 capture tools. A
 *       release build ignores them.</li>
 * </ul>
 *
 * @param ordered       the export tries the lane compositor at all
 * @param projectPolicy the project's own layer order decides (false only when forced)
 * @param readback      raw frames are read back for the capture tools
 */
public record LaneExportSwitch(boolean ordered, boolean projectPolicy, boolean readback) {

    /** For this build. */
    @NonNull
    public static LaneExportSwitch of(boolean forceOrdered, boolean projectOrder, boolean samples) {
        return of(BuildConfig.DEBUG, forceOrdered, projectOrder, samples);
    }

    @NonNull
    public static LaneExportSwitch of(boolean debugBuild, boolean forceOrdered, boolean projectOrder,
                                      boolean samples) {
        boolean forced = debugBuild && forceOrdered;
        return new LaneExportSwitch(forced || projectOrder, projectOrder, debugBuild && samples);
    }
}
