package android.view;

/** Counts its taps, and keeps what it was asked to do later. */
public class View {
    public static final int VISIBLE = 0, GONE = 8;
    public int taps, window = VISIBLE;
    public Runnable later;
    public long after;

    public int getWindowVisibility() { return window; }

    public boolean performClick() { taps++; return true; }

    public boolean postDelayed(Runnable r, long ms) { later = r; after = ms; return true; }
}
