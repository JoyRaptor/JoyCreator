package com.fadcam.ui.faditor.sound;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.List;

/** Effect cards that cover only a stretch of a sound (W1-P014, pick E1). A button shows only for a kind that can be done. */
public interface StretchCards {
    String CLEAN = "clean", QUIET = "quiet", BLEEP = "bleep";

    /** The picked stretch in one piece of the recording, in the recording's own time. */
    final class Part {
        @NonNull public final AudioClip clip;
        public final long from, to;

        public Part(@NonNull AudioClip clip, long from, long to) {
            this.clip = clip;
            this.from = from;
            this.to = to;
        }
    }

    /** A stretch that is being cleaned. */
    final class Making {
        @NonNull public final Uri source;
        @Nullable public final String lane;
        public final long from, to;
        /** How far it is, 0 to 1. */
        public volatile float done;

        Making(@NonNull Uri source, @Nullable String lane, long from, long to) {
            this.source = source;
            this.lane = lane;
            this.from = from;
            this.to = to;
        }

        boolean in(@NonNull AudioClip c) {
            return source.equals(c.getSourceUri()) && java.util.Objects.equals(lane, c.getLayerId());
        }
    }

    boolean can(@NonNull String kind);

    /** Whether all of it has this card already: the button is lit, and takes it off. */
    boolean on(@NonNull String kind, @NonNull List<Part> parts);

    /** Put the card on, or take it off where it is on: one Undo. */
    void press(@NonNull String kind, @NonNull List<Part> parts);

    /** What is being cleaned now. */
    @NonNull List<Making> making();
}
