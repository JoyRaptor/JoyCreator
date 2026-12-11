package com.fadcam.ui.library;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.util.List;

/**
 * FLD-d second pass: Detect's way onto a Story Board (owner's picks B2, E2, I3, J2). Detect's snapshots go on
 * Detect's own board, made the first time, each tagged with what Detect found. Call off the main thread.
 */
public final class StoryBoardDetect {

    private StoryBoardDetect() {}

    /** How many snapshots were added (already pinned ones are not counted), or -1 with no folder or a failed write. */
    public static int pin(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> rows) {
        return StoryBoardData.pinSnapshots(c, rows);
    }
}
