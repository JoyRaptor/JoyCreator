package android.view;

/** Counts its taps, and keeps what it was asked to do later. */
public class View {
    public int taps;
    public Runnable later;
    public long after;

    public boolean performClick() { taps++; return true; }

    public boolean postDelayed(Runnable r, long ms) { later = r; after = ms; return true; }
}
