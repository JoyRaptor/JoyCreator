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

    /**
     * The same, but only what went in from the moment the move began ({@code from}) to when it ended ({@code to}). Another move can
     * be waiting behind this one and be done before the Trash is read again; and a Trash that did not answer before the move would
     * make everything in it look new (12-25). {@code late}: where the move's own things lay in the folder that come into the Trash
     * after its end (a project's copy). One that cannot be told from another stays in the Trash: no Undo is better than a wrong one.
     */
    @NonNull
    public static List<TrashItem> added(@Nullable Collection<TrashItem> before, @Nullable Collection<TrashItem> after,
                                        long from, long to, @NonNull Collection<String> late) {
        List<TrashItem> fresh = added(before, after), out = new ArrayList<>(fresh);
        out.removeIf(t -> t.getDateTrashed() < from || t.getDateTrashed() > to 
                && !(late.contains(t.getOriginalUriString()) && onlyOne(fresh, t, to)));
        return out;
    }

    private static boolean onlyOne(List<TrashItem> all, TrashItem late, long to) {
        int n = 0;
        for (TrashItem t : all) if (t.getDateTrashed() > to && late.getOriginalUriString().equals(t.getOriginalUriString())) n++;
        return n == 1;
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
