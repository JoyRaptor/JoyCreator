package com.fadcam.ui.library;

/** Harness stand-in: saved files go to a list. */
public final class LibraryEditCopies {
    public static final java.util.List<String> SAVED = new java.util.ArrayList<>();
    public static String keyOf(LibraryItem it) { return it.folderPath != null ? it.folderPath : "uri:" + it.uri; }
    public static LibraryItem save(android.content.Context c, LibraryItem s, java.io.File f, String name) { SAVED.add(name); return s; }
}
