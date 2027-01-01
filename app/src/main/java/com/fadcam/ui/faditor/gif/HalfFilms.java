package com.fadcam.ui.faditor.gif;

import java.io.File;

/** What a film being made of a GIF writes before it is whole, and the clearing of it when the app ended in the middle. Pure Java. */
public final class HalfFilms {
    public static final String ROUND = ".gifround.part", FILM = ".giffilm.part";

    /** Nothing this run of the app is writing is older than this. (Some disks keep whole seconds only.) */
    private static final long SINCE = System.currentTimeMillis() - 2000;

    private HalfFilms() { }

    /** Throws out what an earlier run of the app left half made among a project's files. */
    public static void sweep(File assets) { sweep(assets, SINCE); }

    public static void sweep(File assets, long before) {
        File[] half = assets.listFiles((d, name) -> name.endsWith(ROUND) || name.endsWith(FILM));
        if (half != null) for (File f : half) if (f.lastModified() < before) f.delete();
    }
}