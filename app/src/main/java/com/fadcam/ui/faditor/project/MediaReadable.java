package com.fadcam.ui.faditor.project;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.net.Uri;

import androidx.annotation.NonNull;

import java.io.InputStream;

/**
 * Whether a file that would not play can be read at all. Asked only after the player failed, to tell a damaged file
 * (empty, half copied, cut off) from a player that was short of a decoder for a moment.
 */
public final class MediaReadable {
    private MediaReadable() {}

    public static boolean isReadable(@NonNull Context context, @NonNull Uri uri, boolean picture) {
        if (picture) {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, size);
            } catch (Exception e) {
                return false;
            }
            return size.outWidth > 0;
        }
        MediaExtractor film = new MediaExtractor();
        try {
            film.setDataSource(context, uri, null);
            return film.getTrackCount() > 0;
        } catch (Exception e) {
            return false;
        } finally {
            film.release();
        }
    }
}
