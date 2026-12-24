package com.fadcam.forensics.service;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Whether the film a moment came from is still there. Call off the main thread. */
public final class FilmFiles {
    private FilmFiles() {}

    public static boolean gone(Context c, String link) {
        if (link == null || link.isEmpty()) return true;
        Uri u = Uri.parse(link);
        if (!"content".equalsIgnoreCase(u.getScheme())) {
            String path = u.getPath();
            return path == null || !new File(path).exists();
        }
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(u, "r")) {
            return f == null;
        } catch (FileNotFoundException | SecurityException e) {
            return true;
        } catch (Exception e) {
            return false;               // could not be asked: not called gone
        }
    }
}
