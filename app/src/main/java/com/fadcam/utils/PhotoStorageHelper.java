package com.fadcam.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.utils.RecordingStoragePaths.JoyKind;

import cc.joycreator.photo.PhotoSaver;

/** The door to {@link PhotoSaver} for those who take photos. */
public final class PhotoStorageHelper {

    /** Which camera, or the screen: each has its room in the app's own folder, and its word in the file's name. */
    public enum ShotSource {
        BACK(JoyKind.PHOTO, RecordingStoragePaths.ShotSource.BACK), SELFIE(JoyKind.SELFIE, RecordingStoragePaths.ShotSource.SELFIE),
        FADREC(JoyKind.SCREENSHOT, RecordingStoragePaths.ShotSource.FADREC);

        final JoyKind kind;
        final RecordingStoragePaths.ShotSource room;

        ShotSource(JoyKind kind, RecordingStoragePaths.ShotSource room) {
            this.kind = kind;
            this.room = room;
        }
    }

    private PhotoStorageHelper() { }

    @Nullable public static Uri saveJpegBitmap(@NonNull Context c, @NonNull Bitmap photo) { return saveJpegBitmap(c, photo, false); }

    @Nullable public static Uri saveJpegBitmap(@NonNull Context c, @NonNull Bitmap photo, boolean stamp) {
        return saveJpegBitmap(c, photo, stamp, ShotSource.BACK);
    }

    @Nullable public static Uri saveJpegBitmap(@NonNull Context c, @NonNull Bitmap photo, boolean stamp, @NonNull ShotSource from) {
        return saveJpegBitmap(c, photo, stamp, from, null);
    }

    /** Where the photo is now, or null when it could not be kept. The picture stays the caller's. */
    @Nullable public static Uri saveJpegBitmap(@NonNull Context c, @NonNull Bitmap photo, boolean stamp, @NonNull ShotSource from, @Nullable String more) {
        return PhotoSaver.save(c, photo, from.kind, from.room, stamp, more);
    }
}
