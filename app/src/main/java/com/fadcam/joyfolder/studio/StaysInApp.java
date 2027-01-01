package com.fadcam.joyfolder.studio;

import android.content.Context;

import com.fadcam.BuildConfig;

import java.io.File;

/**
 * A project a test made on a phone in use: it, its films and its exports never go into the Joy Creator folder, nor into the
 * folder's Trash. The mark is a file beside the projects, named by the project's id, so a copy of the project has none. The app
 * only reads it; what writes it is test code (TestProject). A release build does not know it.
 */
public final class StaysInApp {
    static final String DIR = "faditor/stays_in_app";

    private StaysInApp() {}

    public static boolean is(Context c, String projectId) { return is(BuildConfig.DEBUG, c.getFilesDir(), projectId); }

    static boolean is(boolean debug, File files, String projectId) { return debug && new File(files, DIR + "/" + projectId).isFile(); }
}
