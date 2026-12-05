package com.fadcam.ui.faditor.sprite;

import java.util.List;

/**
 * DOOR-4: a JoyBrush drawing that started as a Studio frame ("Paint on this frame in JoyBrush") goes back into the
 * project it came from, with no "Where should I take it?". Pure, so the rule is tested without a phone.
 */
public final class BoardReturn {
    private BoardReturn() {}

    /** The project to go straight back into, or null to ask as before (none named, or it is gone). */
    public static String target(String returnId, List<String> projectIds) {
        if (returnId == null || returnId.isEmpty() || projectIds == null) return null;
        return projectIds.contains(returnId) ? returnId : null;
    }
}
