package com.fadcam.ui.faditor.sprite;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Writes a sheet's picture, whole or not at all. {@link Bitmap#compress} does not throw when the phone is full: it
 * answers false and leaves a cut-off file, which then opened as "Sheet image missing" with nothing said at the import.
 */
public final class SheetPng {
    private SheetPng() {}

    /** False when the picture did not reach the disk whole; nothing is left behind then. */
    public static boolean write(@NonNull Bitmap picture, @NonNull File to) {
        boolean ok = false;
        try (FileOutputStream out = new FileOutputStream(to)) {
            ok = picture.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            ok = false;
        } finally {
            if (!ok) to.delete();
        }
        return ok;
    }
}
