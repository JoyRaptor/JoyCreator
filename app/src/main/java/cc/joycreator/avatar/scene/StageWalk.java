package cc.joycreator.avatar.scene;

/**
 * Walking across a scene's stage and off either side (a port of the pilot's {@code al-stage-walk.js}: reach, at). A cast member stands at
 * a PLACE (its item's x, y, size) and its walk starts from there; the walk is kept in the character's own drawing units from that place,
 * so the same take plays in any frame shape. How far it may go is measured on the STAGE, not the frame: the frame is only a shape and
 * changing it moves nothing. Pure numbers; the walker takes {@link #reach} as its limits.
 */
public final class StageWalk {
    /** How far past either side of the stage it may walk, as a part of the stage's width. */
    public static final double BEYOND = 1.0 / 3;

    private StageWalk() {
    }

    /**
     * The walker's room for a cast member standing at stage x {@code itemX} whose drawing is scaled {@code k} on the stage: {furthest
     * left, furthest right}, in its own drawing units from its place (0 is always inside: a character placed outside can walk back).
     */
    public static double[] reach(double itemX, double k) {
        double out = SceneGeometry.W * BEYOND, kk = Math.max(1e-6, k);
        return new double[]{Math.min(0, (-out - itemX) / kk), Math.max(0, (SceneGeometry.W + out - itemX) / kk)};
    }

    /** Where a cast member stands across the stage right now: its place plus however far it has walked (its drawing's {@code rootX}). */
    public static double at(double itemX, double rootX, double k) {
        return itemX + rootX * k;
    }
}
