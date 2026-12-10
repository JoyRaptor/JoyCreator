package com.fadcam.ui.faditor.compositor;

/** Harness-only door into the package-private {@link PreviewDrawPacer} (PreviewDrawPacerTest). */
public final class PreviewDrawPacerProbe {
    private final PreviewDrawPacer p = new PreviewDrawPacer();
    public void onDecoderFrame(long nowNs) { p.onDecoderFrame(nowNs); }
    public long onStateChange(long nowNs) { return p.onStateChange(nowNs); }
    public long onCheck(long nowNs) { return p.onCheck(nowNs); }
    public void onDrawStart() { p.onDrawStart(); }
}
