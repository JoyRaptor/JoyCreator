package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;

/** Effect cards that cover only a stretch of a sound (W1-P014, pick E1). A button shows only for a kind that can be done. */
public interface StretchCards {
    String CLEAN = "clean", QUIET = "quiet", BLEEP = "bleep";

    boolean can(@NonNull String kind);

    /** Put the card on {@code clip} from {@code fromMs} to {@code toMs} of its source: one Undo. */
    void add(@NonNull String kind, @NonNull AudioClip clip, long fromMs, long toMs);
}
