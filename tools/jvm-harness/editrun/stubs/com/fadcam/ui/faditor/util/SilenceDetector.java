package com.fadcam.ui.faditor.util;

import java.util.List;

/** Harness stand-in: the test says what is quiet. */
public class SilenceDetector {
    public interface Callback { void onResult(List<long[]> keep, int gaps, long saved); void onError(Exception e); }
    public static java.util.function.LongFunction<List<long[]>> keeps;
    public SilenceDetector(android.content.Context c) { }
    public void detect(android.net.Uri u, long in, long out, float s, Callback b) { new Thread(() -> b.onResult(keeps.apply(out), 1, 1)).start(); }
    public void shutdown() { }
}
