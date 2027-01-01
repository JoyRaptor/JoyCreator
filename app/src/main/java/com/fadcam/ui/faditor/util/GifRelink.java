package com.fadcam.ui.faditor.util;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.RelinkIndex;

import java.util.ArrayList;
import java.util.List;

/** Who is meant when a GIF takes the place of another file (STU-giftrack): the places are those of {@link RelinkIndex}. */
public final class GifRelink {
    /** A GIF is not filmed longer than this for a long piece; the piece then ends where the film does. */
    private static final long LONGEST_MS = 60_000;

    private GifRelink() { }

    /** The file this place has now; null for a sound, and for a place that is no more. */
    @Nullable
    public static Uri had(@NonNull Timeline t, int place) {
        if (RelinkIndex.isImageLayer(place)) {
            int at = RelinkIndex.imageLayer(place);
            String uri = at < t.getTextOverlays().size() ? t.getTextOverlays().get(at).getImageUri() : null;
            return uri == null ? null : Uri.parse(uri);
        }
        if (RelinkIndex.isLayerFilm(place)) {
            int at = RelinkIndex.position(place);
            return at < t.getOverlayClips().size() ? t.getOverlayClips().get(at).getSourceUri() : null;
        }
        return RelinkIndex.isMainClip(place) && place < t.getClipCount() ? t.getClip(place).getSourceUri() : null;
    }

    /** The place of a clip that plays {@code file}, on the film's track or on a layer; {@link RelinkIndex#NONE} when none does. */
    public static int clipOf(@NonNull Timeline t, @NonNull Uri file) {
        for (int i = 0; i < t.getClipCount(); i++) if (file.equals(t.getClip(i).getSourceUri())) return i;
        for (int i = 0; i < t.getOverlayClips().size(); i++) if (file.equals(t.getOverlayClips().get(i).getSourceUri())) return RelinkIndex.ofLayerFilm(i);
        return RelinkIndex.NONE;
    }

    private static List<Clip> playing(Timeline t, Uri file) {
        List<Clip> all = new ArrayList<>();
        for (int i = 0; i < t.getClipCount(); i++) if (file.equals(t.getClip(i).getSourceUri())) all.add(t.getClip(i));
        for (Clip c : t.getOverlayClips()) if (file.equals(c.getSourceUri())) all.add(c);
        return all;
    }

    /** How long the film must be for the pieces of {@code file} to keep their length. */
    public static long lasts(@NonNull Timeline t, @NonNull Uri file) {
        long most = 0;
        for (Clip c : playing(t, file)) most = Math.max(most, c.getOutPointMs());
        return Math.min(most, LONGEST_MS);
    }

    /** Every clip that plays {@code film} was made of {@code gif}. */
    public static void note(@NonNull Timeline t, @NonNull Uri film, @NonNull Uri gif) {
        for (Clip c : playing(t, film)) c.setGif(gif);
    }
}