package com.fadcam.ui.lobby.comic;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;

/** For walks that go through the lobby before the page of panels; both are in the app. */
public final class OldLobby {
    @Nullable private static Boolean was;

    private OldLobby() {}

    /** Before the app is opened. */
    public static void open() {
        if (was == null) was = ComicPrefs.on(app());
        ComicPrefs.setOn(app(), false);
    }

    /** As it was chosen before. */
    public static void back() {
        if (was != null) ComicPrefs.setOn(app(), was);
        was = null;
    }

    private static Context app() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
}
