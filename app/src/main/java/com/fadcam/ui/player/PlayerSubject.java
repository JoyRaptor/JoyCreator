package com.fadcam.ui.player;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryVideoActions;

/**
 * The Library card a video was opened from, handed to the player beside its intent (a card is not parcelable). The
 * player needs the whole card for the Library's own actions (where the file lives, for Recently deleted); a video
 * opened from anywhere else gets a card made from its link.
 */
public final class PlayerSubject {

    private static LibraryItem pending;

    private PlayerSubject() {}

    /** The Library, just before it opens the player on this card. */
    public static synchronized void hand(@NonNull LibraryItem it) { pending = it; }

    /** The player, as it opens {@code uri}: the card handed for it, else one made from the link. */
    @NonNull
    static synchronized LibraryItem take(@NonNull Uri uri, @Nullable String name, @Nullable String category,
                                         @Nullable String mime) {
        LibraryItem it = pending;
        pending = null;
        if (it != null && uri.toString().equals(it.uri)) return it;
        return LibraryVideoActions.item(uri, name, category, mime);   // a sound from another app plays as a sound (LIB-v4)
    }
}
