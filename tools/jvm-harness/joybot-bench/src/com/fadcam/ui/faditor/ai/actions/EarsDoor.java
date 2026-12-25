package com.fadcam.ui.faditor.ai.actions;

import android.net.Uri;

import java.io.File;
import java.util.List;

/** Lets the bench say what Joybot's sound tools hear: its films and sounds are names only, there is nothing to decode. */
public final class EarsDoor {
    private EarsDoor() { }

    public interface Hears {
        int[] levels(String sound, long from, long to) throws Exception;
        List<long[]> notQuiet(String sound, long from, long to) throws Exception;
        File clean(String sound, String chain) throws Exception;
    }

    public static void put(Hears h) {
        SoundEars.forTests = new SoundEars.Hearing() {
            @Override public int[] levels(Uri s, long from, long to) throws Exception { return h.levels(s.toString(), from, to); }
            @Override public List<long[]> notQuiet(Uri s, long from, long to, float sens) throws Exception { return h.notQuiet(s.toString(), from, to); }
            @Override public SoundEars.Clean clean(File dir, Uri s, long from, long to, String chain) throws Exception {
                return new SoundEars.Clean(h.clean(s.toString(), chain), true);
            }
        };
    }
}
