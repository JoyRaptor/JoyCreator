package android.net;

/** Harness stand-in: a file on this computer. */
public final class Uri {
    private final String path;
    private Uri(String p) { path = p; }
    public static Uri fromFile(java.io.File f) { return new Uri(f.getPath()); }
    public static Uri parse(String s) { return new Uri(s); }
    public String getPath() { return path; }
    public String getScheme() { return "file"; }
    @Override public String toString() { return path; }
}
