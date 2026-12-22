package com.fadcam.services;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.FLog;

import java.io.File;

/**
 * The file made for a take before its first picture. A take that never got a byte leaves nothing in the Library.
 * One byte is enough to keep it, and a size that cannot be read keeps it too.
 */
final class EmptyTake {
    private static final String TAG = "EmptyTake";
    @Nullable private File file;
    @Nullable private Uri doc;

    void made(@Nullable File file, @Nullable Uri doc) {
        this.file = file;
        this.doc = doc;
    }

    /** After the recorder has let go of the file. True when an empty one was there and is gone. */
    boolean removeIfEmpty(@NonNull Context c, @Nullable ParcelFileDescriptor open) {
        File f = file;
        Uri d = doc;
        made(null, null);
        boolean gone = false;
        try {
            if (f != null) gone = f.isFile() && f.length() == 0 && f.delete();
            else if (d != null && open != null && open.getStatSize() == 0) {     // -1 means unknown
                DocumentFile df = DocumentFile.fromSingleUri(c, d);
                gone = df != null && df.delete();
            }
        } catch (Exception e) {
            FLog.w(TAG, "could not look at the take's file; it stays", e);
        }
        if (gone) FLog.i(TAG, "removed the empty file of a take that never began");
        return gone;
    }
}
