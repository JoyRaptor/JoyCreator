package com.fadcam.ui.faditor.audio;

/** Harness stand-in: no noise model on this computer. */
public final class VoiceCleanFile {
    public interface Done { void finished(String error); }
    public interface Progress { void onProgress(float p); }
    public static Runnable clean(android.content.Context c, android.net.Uri u, String in, long ms, java.io.File out, Progress p, Done d) {
        d.finished("no noise model here");
        return () -> { };
    }
}
