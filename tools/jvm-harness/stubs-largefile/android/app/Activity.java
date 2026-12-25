package android.app;

/** One that can be left. */
public class Activity {
    public boolean finishing, destroyed;

    public boolean isFinishing() { return finishing; }

    public boolean isDestroyed() { return destroyed; }
}
