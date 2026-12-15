package com.fadcam.ui.faditor.model;

/**
 * STU-8 A-1: the gate in front of "something was edited, redraw the picture".
 *
 * <p>Every edit in the editor already ends in one call ({@code scheduleAutoSave}). That call now asks for ONE redraw
 * of the picture for the coming frame, so a change made while paused shows at once instead of waiting for the
 * playhead to move (owner 12-13: "I added a mask and nothing happened until I nudged the playhead"). Before, each of
 * some 220 edit sites had to remember to ask, and 187 of them did not.</p>
 *
 * <p>Two things this gate guarantees, whatever calls it: any number of edits inside one frame give one redraw, and a
 * redraw that itself touches the project cannot ask for another (which would redraw every frame for ever). Plain
 * Java, tested off the phone ({@code tools/jvm-harness/run-editpulse.sh}).</p>
 */
public final class EditPulse {
    private boolean queued;
    private boolean running;

    /**
     * An edit happened.
     *
     * @return true when the caller must queue ONE redraw for the coming frame; false when one is already queued or
     *         the redraw itself is what is asking
     */
    public boolean request() {
        if (queued || running) return false;
        queued = true;
        return true;
    }

    /** The queued redraw starts now. Edits from here until {@link #end()} do not queue another. */
    public void begin() {
        queued = false;
        running = true;
    }

    /** The redraw is over (call it in a {@code finally}). */
    public void end() {
        running = false;
    }

    /** The queued redraw will not run after all (the screen is closing): the next edit may queue again. */
    public void drop() {
        queued = false;
        running = false;
    }

    public boolean isQueued() { return queued; }
}
