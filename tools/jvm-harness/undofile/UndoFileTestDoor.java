package com.fadcam.ui.faditor.sprite;

import com.fadcam.joyfolder.WholeFile;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Test only: {@link UndoFile} on a phone whose room runs out. */
public final class UndoFileTestDoor {
    public static void write(File f, String head, List<String> undo, List<String> redo, WholeFile.Opener o) throws IOException {
        UndoFile.write(f, head, undo, redo, o);
    }
}
