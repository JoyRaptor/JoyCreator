package com.fadcam.ui.faditor.tools;

/**
 * Who has announced the current slider gesture. The platform only says "tracking started" once the finger moves
 * sideways, so a fine drag that begins straight downwards has to be announced, and closed, by the slider itself.
 */
public final class FineGesture {
    private boolean platform;
    private boolean ours;

    public void down() {
        platform = false;
        ours = false;
    }

    public void platformStarted() { platform = true; }

    public void platformStopped() { platform = false; }

    /** Fine mode began. True when the slider must announce the start itself. */
    public boolean enterFine() {
        if (platform || ours) return false;
        ours = true;
        return true;
    }

    /** The finger lifted. True when the slider must close a gesture it announced. */
    public boolean end() {
        boolean close = ours;
        ours = false;
        return close;
    }
}
