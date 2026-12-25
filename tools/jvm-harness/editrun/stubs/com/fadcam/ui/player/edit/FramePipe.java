package com.fadcam.ui.player.edit;

/** Harness stand-in: nothing here draws. */
final class FramePipe {
    static final String FRAMES = "joy-frames";
    interface Drawer { android.graphics.Bitmap draw(int i) throws Exception; }
    static FramePipe start(android.content.Context c, int n, Drawer d) { throw new UnsupportedOperationException(); }
    String path() { return ""; }
    void end() { }
}
