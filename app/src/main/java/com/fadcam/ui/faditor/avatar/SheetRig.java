package com.fadcam.ui.faditor.avatar;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.Map;

/**
 * "Build a rig from this sheet" (SPEC_20260910_SEMANTIC_CELLS 5.3). A SpriteLab sheet whose mouth frames
 * are already assigned to visemes carries that map in its JSON; the rig built from it starts with the same
 * map, so the voice drives the mouth with no re-assigning. Pure: no Android, no storage.
 */
public final class SheetRig {
    private SheetRig() {}

    /** True when the sheet has at least one viseme assigned, which is what makes a rig worth building from it. */
    public static boolean isReady(@NonNull SpriteSheet sheet) {
        return !sheet.getVisemeMap().isEmpty();
    }

    /**
     * The standard biped rig drawing from this sheet, its viseme map taken from the sheet when the sheet has
     * one (otherwise the default seeded map stays). A blank name falls back to the sheet's name.
     */
    @NonNull
    public static AvatarRig build(@NonNull SpriteSheet sheet, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = sheet.getName();
        AvatarRig rig = AvatarRigTemplates.bipedTemplate(n, sheet.getId());
        if (isReady(sheet)) {
            rig.getVisemeMap().clear();
            for (Map.Entry<String, Integer> e : sheet.getVisemeMap().entrySet()) {
                rig.getVisemeMap().put(e.getKey(), e.getValue());
            }
        }
        return rig;
    }
}
