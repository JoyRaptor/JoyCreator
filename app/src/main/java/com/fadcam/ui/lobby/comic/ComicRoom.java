package com.fadcam.ui.lobby.comic;

import android.graphics.Bitmap;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What one panel of the lobby's page shows. The lobby fills it in; {@link ComicPage} draws it. */
public final class ComicRoom {

    /** What stands in the corner for something new. */
    public enum Mark { PLUS, RECORD, ARROW }

    /** Its key on the launch list ("room_studio"...). */
    @NonNull public final String key;
    @NonNull public final String title;
    public final int from, to;
    /** The last thing made there and how long ago; or, with nothing made yet, what the room is for. */
    @NonNull public String last = "", when = "";
    /** What the corner does, in words ("New film"). */
    @NonNull public String fresh = "";
    /** False: nothing made yet, and the picture shows what can be done here. */
    public boolean own;
    @NonNull public Mark mark = Mark.PLUS;
    @Nullable public Bitmap picture;
    /** Which picture that is, so the same one is not read twice. */
    @Nullable public String source;
    /** The picture is words: seen whole from side to side, never cut (TitleScreen). */
    public boolean wide;
    /** Shown until there is one. */
    @DrawableRes public int standIn;

    public ComicRoom(@NonNull String key, @NonNull String title, int from, int to) {
        this.key = key;
        this.title = title;
        this.from = from;
        this.to = to;
    }
}
