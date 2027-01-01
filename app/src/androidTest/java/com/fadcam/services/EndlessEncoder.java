package com.fadcam.services;

import java.lang.reflect.Field;

/** CAP-screentail: the old screen recorder's picture encoder never says that it has ended. */
public final class EndlessEncoder {
    private EndlessEncoder() { }

    /** False: this app does not wait for that, so there is nothing to keep from it. */
    public static boolean set(boolean on) throws Exception {
        try {
            Field f = Class.forName("com.fadcam.fadrec.encoding.ScreenRecordingPipeline").getDeclaredField("endlessForTest");
            f.setAccessible(true);
            f.setBoolean(null, on);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }
}
