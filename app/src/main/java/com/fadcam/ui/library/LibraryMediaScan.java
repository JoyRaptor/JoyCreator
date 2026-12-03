package com.fadcam.ui.library;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.joyfolder.FileKind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Every picture and video the Library shows from the Joy Creator folder, for Joybot's Library-wide index
 * (BOT-4 M8). One walk of the folder, no thumbnails. Call off the main thread.
 */
public final class LibraryMediaScan {
    private LibraryMediaScan() { }

    /** A picture or video in the Library: a stable key, a readable name and a content uri to open it. */
    public static final class Media {
        @NonNull public final String key;
        @NonNull public final String name;
        @NonNull public final String uri;
        public final long size;
        public final long modified;
        public final boolean video;

        Media(String key, String name, String uri, long size, long modified, boolean video) {
            this.key = key;
            this.name = name;
            this.uri = uri;
            this.size = size;
            this.modified = modified;
            this.video = video;
        }
    }

    @NonNull
    public static List<Media> read(@NonNull Context c) {
        List<Media> out = new ArrayList<>();
        FolderReader.Result r = FolderReader.read(c.getApplicationContext(), new HashSet<>());
        for (LibraryItem it : r.items) {
            if (it.uri == null || it.kind.hiddenByDefault()) continue;
            boolean video = it.fileKind == FileKind.VIDEO;
            if (!video && it.fileKind != FileKind.IMAGE) continue;
            String name = it.fileName != null ? it.fileName : it.name;
            out.add(new Media(it.key, name, it.uri, it.size, it.modified, video));
        }
        return out;
    }
}
