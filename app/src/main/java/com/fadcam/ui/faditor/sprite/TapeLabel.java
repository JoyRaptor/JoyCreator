package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The words on a sprite's timeline tape (SPEC_SEMANTIC_CELLS 5.1): what the drawing or the animation at a keyframe
 * is CALLED, so a take reads as "blink, talk, wave" instead of a row of small pictures.
 */
public final class TapeLabel {

    private TapeLabel() {}

    /** The animation's name for an animation key, the cell's name for a cell key; null when it has none. */
    @Nullable
    public static String of(@Nullable SpriteSheet sheet, @NonNull FrameTrack.Key key) {
        if (sheet == null) return null;
        String name;
        if (key.presetId != null) {
            SpriteSheet.Preset p = sheet.presetById(key.presetId);
            name = p == null ? null : p.name;
        } else if (key.cellIndex >= 0 && key.cellIndex < sheet.cellCount()) {
            name = sheet.cellName(key.cellIndex);
        } else {
            name = null;
        }
        if (name == null) return null;
        name = name.trim();
        return name.isEmpty() ? null : name;
    }

    /** How wide the words may run: from their key to the next one (or the item's end), less a gap. */
    public static float room(float keyX, float nextKeyX, float itemEndX, float gap) {
        return Math.max(0f, Math.min(nextKeyX, itemEndX) - keyX - gap);
    }
}
