package cc.joycreator.avatar.ui;

/**
 * Item 43 (lane O): what a view shows, as numbers, kept from the last time it was drawn. {@link #changed} says whether the numbers
 * now differ, so something asked every frame redraws only when it would look different (the room's views redrawing on every vsync
 * kept the Note 9 a frame behind for good). Pure Java, checked on the JVM (ChangesTest).
 */
public final class Changes {
    private double[] last;

    /** True the first time and whenever {@code now} differs from the numbers last seen (which it then keeps). */
    public boolean changed(double[] now) {
        if (last != null && java.util.Arrays.equals(last, now)) return false;
        last = now == null ? null : now.clone();
        return true;
    }

    /** Forget what was seen: the next {@link #changed} is true. */
    public void reset() {
        last = null;
    }
}
