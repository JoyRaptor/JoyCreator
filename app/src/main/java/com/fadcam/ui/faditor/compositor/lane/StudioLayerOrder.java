package com.fadcam.ui.faditor.compositor.lane;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.FaditorProject;

/**
 * True layer order's rollout gate: the project control, new projects, and the normal editor render
 * routes.
 *
 * <p>STU-7 S4 (owner 11-28: built work is never hidden behind a launch key): True layer order is on
 * in every build. The Canvas sheet's tick reaches release, and a project that has it ticked exports
 * through the ordered route there. The debug-only switch that used to gate this is gone (no test
 * tool set it). New projects still start in legacy order until the preview fallbacks (S5 to S8) and
 * the Note 9 gate run land; S9 flips {@link #newProject}.
 */
public final class StudioLayerOrder {
    private StudioLayerOrder() {}

    /** True layer order can be chosen and is honoured, in release and debug alike. */
    public static boolean enabled(@NonNull Context context) {
        return true;
    }

    /** A new project, in legacy order until S9 makes true order the default. */
    @NonNull
    public static FaditorProject newProject(@NonNull Context context, @NonNull String name) {
        var project = new FaditorProject(name);
        project.setTrueLayerOrder(false);
        return project;
    }
}
