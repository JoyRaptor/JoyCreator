package com.fadcam.ui.faditor.layers;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The key tracks a timeline row shows as diamonds (DOC-1t, 12-10): the item's own key set and, for a Studio document,
 * its Scroll / Zoom / Aspect keys, which live in the document's own set (item-local, like a text's keys) and used to
 * show only in its drawer. The row's diamonds, their hit test and their drag all read this one list.
 * Android-free, so the JVM harness tests it ({@code DocObjectTest}).
 */
public final class RowKeys {

    /** Keys this close together are one diamond. */
    public static final long TOGETHER_MS = 66L;

    private RowKeys() {}

    /** {@code own}: the row's key set ({@code LayerRowRenderer.keyframeSetOf}); {@code text}: the row's text overlay. */
    @NonNull
    public static List<KeyframeTrack> tracksOf(@Nullable KeyframeSet own, @Nullable TextOverlayItem text) {
        List<KeyframeTrack> out = new ArrayList<>();
        if (own != null) for (KeyframeTrack t : own.tracks()) out.add(t);
        if (text != null && text.getDocObject() != null) {
            for (KeyframeTrack t : text.getDocObject().keys().tracks()) out.add(t);
        }
        return out;
    }
}
