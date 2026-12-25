package com.fadcam.ui.faditor.waveform;

/** Harness stand-in. */
public final class PcmSidecar {
    public interface BakeCallback { void onBaked(java.io.File f); void onFailed(String m); }
    public static boolean isBaked(android.content.Context c, android.net.Uri u) { return true; }
    public static void bakeAsync(android.content.Context c, android.net.Uri u, BakeCallback b) { }
}
