package com.fadcam.ui.faditor.tools;

import android.content.Context;

import androidx.annotation.NonNull;

/**
 * Where a drawer stands on a wide window, as ONE header button cycles it (owner 12-11: "These two icons don't need to
 * be there at the same time. It should be one icon that toggles between the two."): dropped down, beside the picture
 * (the editing desk), or beside it full height (the tall column), then back. The button shows where the drawer is
 * now; a tap moves it on. Shared by Studio's object drawers and VisLab's editor drawer; the saved choice is
 * {@link DrawerPlace}'s, so both rooms follow it. A layout choice, never an undo step.
 *
 * <p>Its icon and words are {@link DrawerSpotLook}. Pure apart from {@link #save}, for the JVM harness ({@code tools/jvm-harness/run-vislabplace.sh}).</p>
 */
public enum DrawerSpot {
    DROP, DESK, COLUMN;

    /** The spot the drawer is in now. */
    @NonNull
    public static DrawerSpot of(boolean beside, boolean column) {
        return !beside ? DROP : column ? COLUMN : DESK;
    }

    /** Where one tap moves it: drop, desk, column, drop. */
    @NonNull
    public DrawerSpot next() {
        return this == DROP ? DESK : this == DESK ? COLUMN : DROP;
    }

    /** The saved mode this spot asks for ({@link DrawerPlace#DROP} or {@link DrawerPlace#BESIDE}). */
    @NonNull
    public String mode() {
        return this == DROP ? DrawerPlace.DROP : DrawerPlace.BESIDE;
    }

    /** The saved Tall column switch this spot asks for (off when dropped, so the next beside is the desk). */
    public boolean column() {
        return this == COLUMN;
    }

    /** Write this spot as the app-wide drawer choice; the room then lays itself out again. */
    public void save(@NonNull Context c) {
        DrawerPlace.setMode(c, mode());
        DrawerPlace.setColumn(c, column());
    }
}
