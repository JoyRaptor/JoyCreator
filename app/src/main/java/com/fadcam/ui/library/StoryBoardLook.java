package com.fadcam.ui.library;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

/**
 * FLD-d1 (owner 12-10, pick H3 inverted): the Story Board's look and its remembered choices. The pinboard is the
 * default ("the pin board actually puts people in a different frame of mind where they don't feel like they're
 * looking at files"); the Library's flat cards are the alternative, switched from Joybot's buttons. Kept tidy and
 * legible: numbers, tags and pins stay readable on the paper colour.
 */
final class StoryBoardLook {

    private static final String PREFS = "story_board";
    private static final String KEY_HOUSE = "house_cards";
    private static final String KEY_LAST = "last_board";
    private static final String KEY_THREE = "three_across";

    /** Both looks' colours. */
    final boolean pinboard;
    final int ground, paper, ink, dim, tag, note, noteInk, tape, clip, number, numberInk;

    private StoryBoardLook(boolean pinboard) {
        this.pinboard = pinboard;
        if (pinboard) {
            ground = 0xFF2A1B12;      // the frame's dark wood, behind the cork (FLD-d3: the cork itself is StoryBoardGround's)
            paper = 0xFFE9E2D3;
            ink = 0xFF2B2620;         // 11:1 on the paper
            dim = 0xFF5F574C;         // 5.6:1 on the paper
            tag = 0xFF7A5A14;         // amber ink, 5.3:1 on the paper
            note = 0xFFF3EDB8;
            noteInk = 0xFF3A3420;
            tape = 0xCCF0E2AA;
            clip = 0xFFB3262B;
        } else {
            ground = Studio.GROUND;
            paper = 0xFF111114;
            ink = Studio.INK;
            dim = Studio.INK_FAINT;
            tag = Studio.ARMED;
            note = 0xFF18181D;
            noteInk = Studio.INK;
            tape = 0;
            clip = 0;
        }
        number = Studio.ARMED;
        numberInk = 0xFF050507;
    }

    @NonNull
    static StoryBoardLook of(@NonNull Context c) {
        return new StoryBoardLook(!prefs(c).getBoolean(KEY_HOUSE, false));
    }

    static void setPinboard(@NonNull Context c, boolean pinboard) {
        prefs(c).edit().putBoolean(KEY_HOUSE, !pinboard).apply();
    }

    /**
     * FLD-d3 (owner 12-29): three cards across instead of two. The person's own choice, for every board (it is about
     * their eyes and their screen, not about one story), kept with the look.
     */
    static boolean three(@NonNull Context c) {
        return prefs(c).getBoolean(KEY_THREE, false);
    }

    static void setThree(@NonNull Context c, boolean three) {
        prefs(c).edit().putBoolean(KEY_THREE, three).apply();
    }

    /** The board last shown: where Pin to Story Board puts a pin, and the board the screen opens on. */
    @Nullable
    static String lastBoard(@NonNull Context c) {
        return prefs(c).getString(KEY_LAST, null);
    }

    static void setLastBoard(@NonNull Context c, @Nullable String id) {
        prefs(c).edit().putString(KEY_LAST, id).apply();
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
