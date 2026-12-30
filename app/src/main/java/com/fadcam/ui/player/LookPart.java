package com.fadcam.ui.player;

import androidx.annotation.Nullable;

/** One switch of the player's look ({@link PlayerLook}). Its word is the one Joybot's action takes. Plain Java. */
public enum LookPart {
    AMBIENT("ambient", false), GRAFFITI("graffiti", true), SLANTED("slanted", true), OLD_WAVE("old_wave", false),
    SCISSORS("scissors", false), MIDDLE("middle", false), FILL("fill", false), CAPTIONS("captions", false);

    public final String word;
    /** How it is until the person sets it. */
    final boolean usual;

    LookPart(String word, boolean usual) {
        this.word = word;
        this.usual = usual;
    }

    @Nullable
    public static LookPart of(@Nullable String word) {
        for (LookPart p : values()) if (p.word.equals(word)) return p;
        return null;
    }
}
