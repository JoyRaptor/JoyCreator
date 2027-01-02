package com.fadcam.ui.lobby.comic;

import android.graphics.Bitmap;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What one panel of the lobby's page shows. The lobby fills it in; {@link ComicPage} draws it. */
public final class ComicRoom {

    /** What stands in the corner for something new. */
    public enum Mark { PLUS, RECORD, ARROW, STOP }

    /** Its key on the launch list ("room_studio"...). */
    @NonNull public final String key;
    @NonNull public final String title;
    public final int from, to;
    /** The last thing made there and how long ago; or, with nothing made yet, what the room is for. */
    @NonNull public String last = "", when = "";
    /** What the corner does, in words ("New film"). */
    @NonNull public String fresh = "";
    /** What a screen reader says for a line that counts; null: the line itself. */
    @Nullable public String aloud;
    /** A small word over the name that is read with it ("Advanced", VOICE, "Recording"); then {@link #aloud} is the whole. */
    @Nullable public String over;
    /** Something is being recorded here now: a red light stands before the line. */
    public boolean live;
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
    /** It is a photo, and this of it must be seen: left, top, right, bottom, 0..1; four more: what to go closer to in a square window. Null: a painting, which may be cut anywhere. */
    @Nullable public float[] main;
    /** What the room can do, one picture after the other, until something is made there; {@link #standIn} is the first of them. */
    @Nullable public java.util.List<Slide> slides;

    /** One of them: the photo, what of it must be seen ({@link #main}), and what it shows, in a word or two. */
    public static final class Slide {
        public final @DrawableRes int photo;
        final float[] main;
        final String says;

        Slide(@DrawableRes int photo, @NonNull String says, float... main) {
            this.photo = photo;
            this.says = says;
            this.main = main;
        }
    }

    /** Who or what stands in front of that picture, always under the words and seen whole or from the knees up; 0 for nobody. */
    @DrawableRes public int figure;
    /** Where its face is, from its upper left corner, 0..1: the page flies there. */
    public float faceX = .5f, faceY = .5f;
    /** How tall it is against the room under the words: over 1 its feet are outside. */
    public float tall = .96f;
    /** The room's own sign, for work that has no picture. */
    @DrawableRes public int sign;

    /** Somebody to meet in this room. */
    public void meets(@DrawableRes int who, float faceX, float faceY, float tall) {
        figure = who;
        this.faceX = faceX;
        this.faceY = faceY;
        this.tall = tall;
    }

    public ComicRoom(@NonNull String key, @NonNull String title, int from, int to) {
        this.key = key;
        this.title = title;
        this.from = from;
        this.to = to;
    }
}
