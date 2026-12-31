package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.markers.MarkerWorkspace;

/** The editor's bookmarks and regions, as the timeline knows them (STU-regioncut). Not saved with the project: they have their own file. */
public final class FilmMarks {

    @Nullable private MarkerWorkspace.State state;

    /** The marks the editor shows from now on; the same object, so what moves here has moved there. */
    public void set(@Nullable MarkerWorkspace.State s) { state = s; }

    @Nullable public MarkerWorkspace.State state() { return state; }
}
