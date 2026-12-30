package com.fadcam.joyfolder.android;

import android.graphics.Bitmap;

import com.fadcam.joyfolder.WholeFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;

/**
 * Writes a picture whole or not at all. {@link Bitmap#compress} straight into a file does not throw when the phone is full:
 * it answers false and leaves a cut-off picture, which was then sent, shown in the lobby or put in a film (12-25).
 */
public final class WholePicture {
    private WholePicture() { }

    public static void png(Bitmap b, File to) throws IOException {
        write(b, Bitmap.CompressFormat.PNG, 100, to);
    }

    public static void write(Bitmap b, Bitmap.CompressFormat as, int quality, File to) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (!b.compress(as, quality, o)) throw new IOException("the picture could not be packed");
        WholeFile.write(to, o.toByteArray());
    }
}
