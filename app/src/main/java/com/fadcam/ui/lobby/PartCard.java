package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.SheetName;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

/**
 * What a Library item is on the lobby's Recent work row (sheet, character, VisLab look, TextLab look) and whether its
 * card plays a moving sheet. Plain data, testable off the phone; {@link LobbyFragment} words and draws it.
 */
public final class PartCard {

    public enum What { SHEET, CHARACTER, VIS_LOOK, TEXT_LOOK }

    private PartCard() {}

    @NonNull
    public static What of(@NonNull LibraryItem it) {
        if (it.kind == LibraryKind.SPRITE_SHEETS) return What.SHEET;
        if (it.kind == LibraryKind.AVATARS) return What.CHARACTER;
        // the test LibraryGlance.isTextLabLook makes (kept here so this stays plain data, off the Library's reader)
        if (it.kind == LibraryKind.SUPPLIES && it.folderPath != null
                && it.folderPath.toLowerCase(java.util.Locale.ROOT).endsWith(".text.json")) return What.TEXT_LOOK;
        return What.VIS_LOOK;
    }

    /** The sheet file name the card plays a frame at a time, or null: the picture is a still. */
    @Nullable
    public static String sheetOf(@NonNull LibraryItem it) {
        // a look's preview is a 5 x 4 sheet of frames (12-05 Note 9: shown whole on the card); the Library plays it
        return it.thumbSheet != null && SheetName.parse(it.thumbSheet) != null ? it.thumbSheet : null;
    }
}
