package com.fadcam.ui.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.model.TrashItem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * Library "Undo" after Move to Trash. The several Trash places do not tell a caller which entries a
 * move made, so the Library reads the Trash before and after and puts back exactly the difference
 * (older deleted things are never touched). Pure: tested on a plain JVM.
 */
public final class TrashUndo {
    private TrashUndo() {}

    /** What is in {@code after} and not in {@code before} (TrashItem equality: file name and moment). */
    @NonNull
    public static List<TrashItem> added(@Nullable Collection<TrashItem> before, @Nullable Collection<TrashItem> after) {
        List<TrashItem> out = new ArrayList<>();
        if (after == null) return out;
        for (TrashItem t : after) if (before == null || !before.contains(t)) out.add(t);
        return out;
    }

    /** Folder items, then recordings that came from a chosen folder (SAF), then the app's own recordings. */
    public static void split(@NonNull List<TrashItem> items, @NonNull Predicate<TrashItem> isFolder,
                             @NonNull List<TrashItem> folder,
                             @NonNull List<TrashItem> saf, @NonNull List<TrashItem> own) {
        for (TrashItem t : items) {
            if (isFolder.test(t)) folder.add(t);
            else if (t.isFromSaf()) saf.add(t);
            else own.add(t);
        }
    }
}
