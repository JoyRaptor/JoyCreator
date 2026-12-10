package com.fadcam.ui.faditor.sprite;

/**
 * DEBUG ONLY. The P063 device check's verdict, kept free of Android so tools/jvm-harness can test it
 * (run-spritelab-bench.sh). SpriteLab came back after a Joybot job changed the sheet on disk: PASS only when what it
 * now holds shows BOTH the job's change (the pivot the job set) and the person's own edit made just before leaving.
 */
public final class ReloadBenchJudge {
    private ReloadBenchJudge() {}

    /** How close a pivot must be to the one the job set (pivots are 0..1 of a cell). */
    public static final float PIVOT_EPS = 0.01f;

    /** The job's change is on show: the held pivot is the one the job wrote. */
    public static boolean joybotVisible(float wantX, float wantY, float heldX, float heldY) {
        return Math.abs(wantX - heldX) < PIVOT_EPS && Math.abs(wantY - heldY) < PIVOT_EPS;
    }

    /**
     * The person's edit survived. "pin": the onion ghost they pinned is still pinned (it starts unpinned, -1).
     * "name": the name they typed is still the sheet's name.
     */
    public static boolean editSurvived(String edit, int heldAnchor, String wantName, String heldName) {
        if ("pin".equals(edit)) return heldAnchor >= 0;
        if ("name".equals(edit)) return wantName != null && wantName.equals(heldName);
        return false;
    }

    /** "PASS" only when both hold. */
    public static String verdict(boolean joybotVisible, boolean editSurvived) {
        return joybotVisible && editSurvived ? "PASS" : "FAIL";
    }
}
