package com.fadcam.ui.faditor.ai;

/**
 * One undo press per Joybot request in a room his changes land in live (TAB-1 K7b; the owner's rule: one press, one
 * step). A request often writes more than once (a sheet's cells named, then an animation made from them): the first
 * write opens an undo step, the rest join it, unless the person changed something in between (then his next write is a
 * step of its own, so undoing it never takes their edit with it).
 *
 * <p>The room says how deep its undo history is before and after each write; this remembers the last request and the
 * depth it left. Pure Java for the JVM harness ({@code tools/jvm-harness/run-livesteps.sh}).
 */
public final class LiveSteps {

    private String request;
    private int depth = -1;

    /**
     * True when a write of {@code request} should open its own undo step, with the room's history {@code undoDepth} deep
     * now. A missing request id never joins anything.
     */
    public boolean opens(String request, int undoDepth) {
        return request == null || request.isEmpty() || !request.equals(this.request) || undoDepth != depth;
    }

    /** The write of {@code request} landed, leaving the room's history {@code undoDepth} deep. */
    public void landed(String request, int undoDepth) {
        this.request = request;
        this.depth = undoDepth;
    }

    /** The room took a new state from elsewhere (a reload): the next write opens a step whatever it belongs to. */
    public void forget() {
        request = null;
        depth = -1;
    }
}
