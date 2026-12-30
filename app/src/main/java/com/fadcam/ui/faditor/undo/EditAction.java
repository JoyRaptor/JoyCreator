package com.fadcam.ui.faditor.undo;

import androidx.annotation.NonNull;

/** One step on the undo list: something done to a project that can be taken back and done again. */
public interface EditAction {

    /** Does it, the first time and again on redo. */
    void execute();

    /** Takes it back. */
    void undo();

    /** What it was, in a few words. */
    @NonNull
    String getDescription();
}
