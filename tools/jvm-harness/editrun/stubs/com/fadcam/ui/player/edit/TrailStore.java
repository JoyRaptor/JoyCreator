package com.fadcam.ui.player.edit;

/** Harness stand-in: the trail in memory. */
public final class TrailStore {
    public interface Change { void apply(EditTrail t); }
    private static final EditTrail T = EditTrail.load("");
    public static EditTrail read(android.content.Context c) { return T; }
    public static void change(android.content.Context c, Change ch) { ch.apply(T); }
}
